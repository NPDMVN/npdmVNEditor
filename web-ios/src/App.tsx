import React, { useEffect, useRef, useState } from "react";
import { AdvancedTab } from "./components/AdvancedTab";
import {
  IconAlert,
  IconCloud,
  IconCode,
  IconFiles,
  IconFolderZip,
  IconGlobe,
  IconLayers,
  IconMoon,
  IconRotateCcw,
  IconShare,
  IconShieldCheck,
  IconSliders,
  IconSun,
  IconUpload,
} from "./components/Icons";
import { AboutCreditsCard, IosDetailedGuide } from "./components/IosDetailedGuide";
import { KeepsakeBanner, KeepsakeSealIcon, OrnateDivider } from "./components/KeepsakeArt";
import { QuickModTab } from "./components/QuickModTab";
import { ShareAndGuideTab } from "./components/ShareAndGuideTab";
import { archiveKindLabel, bi, editionTitle, WORKFLOW_STEPS } from "./i18n";
import {
  cloudSafeDefaults,
  type ActiveTab,
  type AppLang,
  type IosInspectionResult,
  type IosPatchPreview,
  type IosQuickModPlan,
  type PlistEntryView,
  type PresetKind,
  type SharedExportMeta,
  type ThemeMode,
} from "./types";
import {
  createSessionFromFiles,
  downloadBytes,
  ensureWasmReady,
  type BundledAssets,
} from "./wasmClient";
import type { IosSession } from "./wasm/dmedit_wasm";

const LANG_KEY = "npdm_ios_lang";
const THEME_KEY = "npdm_ios_theme_v3";

interface BiMessage {
  vi: string;
  en: string;
}

function toBiError(prefixVi: string, prefixEn: string, err: unknown): BiMessage {
  const detail = err instanceof Error ? err.message : String(err);
  return {
    vi: `${prefixVi}: ${detail}`,
    en: `${prefixEn}: ${detail}`,
  };
}

export const App: React.FC = () => {
  const [lang, setLang] = useState<AppLang>(() =>
    localStorage.getItem(LANG_KEY) === "en" ? "en" : "vi"
  );
  const [theme, setTheme] = useState<ThemeMode>(() =>
    localStorage.getItem(THEME_KEY) === "light" ? "light" : "dark"
  );
  const [tab, setTab] = useState<ActiveTab>("quick");

  const [assets, setAssets] = useState<BundledAssets | null>(null);
  const [bootError, setBootError] = useState<BiMessage | null>(null);

  const sessionRef = useRef<IosSession | null>(null);
  const [inspection, setInspection] = useState<IosInspectionResult | null>(null);
  const [plan, setPlan] = useState<IosQuickModPlan>(() => cloudSafeDefaults());
  const [preset, setPreset] = useState<PresetKind>("cloud");
  const [preview, setPreview] = useState<IosPatchPreview | null>(null);
  const [lastAppliedFile, setLastAppliedFile] = useState<string | null>(null);
  const [sharedMeta, setSharedMeta] = useState<SharedExportMeta | null>(null);
  const [busy, setBusy] = useState(false);
  const [errorMsg, setErrorMsg] = useState<BiMessage | null>(null);
  const [statusMsg, setStatusMsg] = useState<BiMessage | null>(null);
  const [dragActive, setDragActive] = useState(false);

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const looseInputRef = useRef<HTMLInputElement | null>(null);

  const t = (vi: string, en: string) => bi(vi, en, lang);

  useEffect(() => {
    localStorage.setItem(LANG_KEY, lang);
    document.documentElement.lang = lang;
    document.title =
      lang === "en"
        ? "npdmVNEditor iOS — Soul Knight 8.9.0 (Offline)"
        : "npdmVNEditor iOS — Soul Knight 8.9.0 (Offline 100%)";
  }, [lang]);

  useEffect(() => {
    localStorage.setItem(THEME_KEY, theme);
    document.documentElement.setAttribute("data-theme", theme);
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute("content", theme === "dark" ? "#161114" : "#F7F1E7");
  }, [theme]);

  useEffect(() => {
    let active = true;
    ensureWasmReady()
      .then((loaded) => {
        if (active) setAssets(loaded);
      })
      .catch((err) => {
        if (active) {
          setBootError(
            toBiError("Lỗi khởi tạo lõi WebAssembly", "WebAssembly init error", err)
          );
        }
      });
    return () => {
      active = false;
      if (sessionRef.current) {
        sessionRef.current.free();
        sessionRef.current = null;
      }
    };
  }, []);

  const refreshInspection = (forcedUid?: string) => {
    const sess = sessionRef.current;
    if (!sess) return;
    const raw = sess.inspect(forcedUid ?? null);
    const parsed = JSON.parse(raw) as IosInspectionResult;
    setInspection(parsed);
    setPlan((prev) => ({
      ...prev,
      selectedUid: parsed.selectedUid,
    }));
  };

  const handleLoadFiles = async (files: FileList | File[]) => {
    if (!assets) return;
    setBusy(true);
    setErrorMsg(null);

    const hasExistingSession = sessionRef.current !== null;
    let nextSession: IosSession | null = null;
    try {
      nextSession = await createSessionFromFiles(files, assets);
      const insp = JSON.parse(nextSession.inspect(null)) as IosInspectionResult;

      if (!insp.entries || insp.entries.length === 0) {
        nextSession.free();
        nextSession = null;
        setErrorMsg({
          vi: hasExistingSession
            ? "Không tìm thấy tệp save Soul Knight (.data hoặc .plist) hợp lệ trong các tệp vừa chọn (phiên đang mở vẫn được giữ nguyên)."
            : "Không tìm thấy tệp save Soul Knight (.data hoặc .plist) hợp lệ trong các tệp vừa chọn.",
          en: hasExistingSession
            ? "No valid Soul Knight save files (.data or .plist) were found in the selection (current session preserved)."
            : "No valid Soul Knight save files (.data or .plist) were found in the selection.",
        });
        return;
      }

      if (sessionRef.current) {
        sessionRef.current.free();
      }
      sessionRef.current = nextSession;
      nextSession = null;

      setInspection(insp);
      setPlan(cloudSafeDefaults(insp.selectedUid));
      setPreset("cloud");
      setPreview(null);
      setLastAppliedFile(null);
      setSharedMeta(null);
      setTab("quick");
      setStatusMsg({
        vi: `Đã nạp thành công "${insp.originalFileName}" (${insp.entries.length} tệp hợp lệ).`,
        en: `Loaded "${insp.originalFileName}" (${insp.entries.length} recognized files).`,
      });
    } catch (err) {
      if (nextSession) {
        nextSession.free();
      }
      setErrorMsg(
        toBiError(
          hasExistingSession
            ? "Không thể nạp gói save vừa chọn (phiên đang mở vẫn được giữ nguyên)"
            : "Không thể nạp gói save vừa chọn",
          hasExistingSession
            ? "Could not load the selected save files (your active session was kept intact)"
            : "Could not load the selected save files",
          err
        )
      );
    } finally {
      setBusy(false);
    }
  };

  const handleCloseSession = () => {
    if (sessionRef.current) {
      sessionRef.current.free();
      sessionRef.current = null;
    }
    setInspection(null);
    setPlan(cloudSafeDefaults());
    setPreset("cloud");
    setPreview(null);
    setLastAppliedFile(null);
    setSharedMeta(null);
    setErrorMsg(null);
    setStatusMsg(null);
    setTab("quick");
  };

  const handleSelectUid = (uid: string) => {
    setPreview(null);
    setErrorMsg(null);
    try {
      refreshInspection(uid);
    } catch (err) {
      setErrorMsg(toBiError("Không thể chuyển UID", "Could not switch UID", err));
    }
  };

  const handlePreview = () => {
    const sess = sessionRef.current;
    if (!sess) return;
    setBusy(true);
    setErrorMsg(null);
    try {
      const raw = sess.preview_patch(JSON.stringify(plan));
      setPreview(JSON.parse(raw) as IosPatchPreview);
    } catch (err) {
      setErrorMsg(toBiError("Lỗi xem trước thay đổi", "Preview error", err));
    } finally {
      setBusy(false);
    }
  };

  const handleApplyAndDownload = () => {
    const sess = sessionRef.current;
    if (!sess) return;
    setBusy(true);
    setErrorMsg(null);
    setStatusMsg(null);
    try {
      const raw = sess.apply_patch(JSON.stringify(plan));
      const parsed = JSON.parse(raw) as IosPatchPreview;
      const bytes = sess.take_last_applied_bytes();
      setPreview(parsed);
      setLastAppliedFile(parsed.outputFileName);
      refreshInspection(parsed.selectedUid);
      downloadBytes(bytes, parsed.outputFileName);
      setStatusMsg({
        vi: `Đã xác minh round-trip & tải xuống "${parsed.outputFileName}". Giải nén chép đè khi game đang tắt hẳn rồi tải lên iOS Cloud Save nhé!`,
        en: `Verified round-trip & downloaded "${parsed.outputFileName}". Unzip and replace while the game is force-closed, then upload to iOS Cloud Save!`,
      });
    } catch (err) {
      setErrorMsg(toBiError("Lỗi áp dụng & đóng gói", "Apply & package error", err));
    } finally {
      setBusy(false);
    }
  };

  const handleRedownload = () => {
    const sess = sessionRef.current;
    if (!sess || !lastAppliedFile) return;
    const bytes = sess.take_last_applied_bytes();
    if (bytes.length > 0) {
      downloadBytes(bytes, lastAppliedFile);
    }
  };

  const handleResetOriginal = () => {
    const sess = sessionRef.current;
    if (!sess) return;
    sess.reset_to_original();
    setPreview(null);
    setLastAppliedFile(null);
    refreshInspection();
    setStatusMsg({
      vi: "Đã hoàn tác toàn bộ phiên làm việc về tệp gốc ban đầu.",
      en: "Reset working session back to original files.",
    });
  };

  const handleDownloadWorking = () => {
    const sess = sessionRef.current;
    if (!sess || !inspection) return;
    try {
      const bytes = sess.export_working_archive();
      const uid = inspection.selectedUid || "iOS";
      const ext = inspection.archiveKind === "imazingApp" ? "imazingapp" : "zip";
      downloadBytes(bytes, `SoulKnight_iOS_${uid}_Custom.${ext}`);
    } catch (err) {
      setErrorMsg(toBiError("Lỗi xuất gói hiện tại", "Export error", err));
    }
  };

  const handleExportShared = () => {
    const sess = sessionRef.current;
    if (!sess || !inspection) return;
    setErrorMsg(null);
    try {
      const raw = sess.prepare_shared_export(inspection.selectedUid);
      const meta = JSON.parse(raw) as SharedExportMeta;
      const bytes = sess.take_last_shared_bytes();
      setSharedMeta(meta);
      downloadBytes(bytes, meta.outputFileName);
    } catch (err) {
      setErrorMsg(toBiError("Lỗi xuất gói chia sẻ ẩn danh", "Sanitized share export error", err));
    }
  };

  const stepIcon = (step: number) => {
    if (step === 1) return <IconFolderZip size={16} />;
    if (step === 2) return <IconUpload size={16} />;
    if (step === 3) return <IconShieldCheck size={16} />;
    return <IconCloud size={16} />;
  };

  const bannerStatus = bootError
    ? t("Lỗi khởi tạo lõi WASM", "WASM core error")
    : !assets
      ? t("Đang khởi tạo lõi Rust/WASM…", "Initializing Rust/WASM…")
      : inspection
        ? t(
            `Đang mở · UID ${inspection.selectedUid || "—"} · ${inspection.hasPlist ? "bplist00" : "Thiếu .plist"}`,
            `Active · UID ${inspection.selectedUid || "—"} · ${inspection.hasPlist ? "bplist00" : "Missing .plist"}`
          )
        : t("Sẵn sàng · Offline 100% trên Safari", "Ready · 100% Offline in Safari");

  const bannerTone: "ok" | "warn" | "danger" = bootError
    ? "danger"
    : inspection && (!inspection.hasPlist || inspection.versionStatus === "unsupported")
      ? "warn"
      : "ok";

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="topbar-inner">
          <div className="brand">
            <img src="./icon-192.png" alt="npdmVNEditor" className="brand-icon" />
            <div style={{ minWidth: 0 }}>
              <div className="brand-title">
                <span>npdmVNEditor</span>
                <span className="pill-ios">Soul Knight 8.9.0</span>
              </div>
              <div className="brand-sub">
                {t(
                  "Gìn giữ từng mảnh ký ức Soul Knight · Offline 100%",
                  "Keeping every Soul Knight memory close · 100% Offline"
                )}
              </div>
            </div>
          </div>
          <div className="topbar-actions">
            <button
              type="button"
              className="display-pill-btn"
              onClick={() => setLang((l) => (l === "vi" ? "en" : "vi"))}
              aria-label={t("Chuyển ngôn ngữ VI / EN", "Switch language VI / EN")}
              title={t("Chuyển sang tiếng Anh", "Switch to Vietnamese")}
            >
              <IconGlobe size={15} />
              <span>{lang === "vi" ? "VI" : "EN"}</span>
            </button>
            <button
              type="button"
              className="display-icon-btn"
              onClick={() => setTheme((m) => (m === "dark" ? "light" : "dark"))}
              aria-label={
                theme === "dark"
                  ? t("Bật giao diện Sáng (Giấy thư cổ)", "Switch to Light mode (Parchment)")
                  : t("Bật giao diện Tối (Đêm đèn vàng)", "Switch to Dark mode (Night Ink)")
              }
              title={
                theme === "dark"
                  ? t("Chiều Tà & Giấy Thư Cổ", "Sunset Parchment (Light)")
                  : t("Đêm Mưa Dưới Ánh Đèn Vàng", "Warm Night Ink (Dark)")
              }
            >
              {theme === "dark" ? <IconSun size={17} /> : <IconMoon size={17} />}
            </button>
          </div>
        </div>
      </header>

      <main className="main-container">
        <div className="split-layout">
          {/* LEFT STICKY SIDEBAR: Keepsake Sunset Banner + Loader + Rail/Summary */}
          <aside className="split-sidebar">
            <KeepsakeBanner
              kicker={t("LƯU BÚT iOS · SOUL KNIGHT 8.9.0", "iOS KEEPSAKE · SOUL KNIGHT 8.9.0")}
              title={
                inspection
                  ? editionTitle(inspection.edition, lang)
                  : t("Soul Knight 8.9.0", "Soul Knight 8.9.0")
              }
              subtitle={t(
                "Giải mã, chỉnh sửa và đồng bộ 8 tệp .data cùng .plist cục bộ trên Safari — không cần Jailbreak.",
                "Decrypt, customize, and sync all 8 .data files plus .plist locally in Safari — no Jailbreak needed."
              )}
              statusLabel={bannerStatus}
              statusTone={bannerTone}
              compact={Boolean(inspection)}
            />

            {/* File Drop / Loader Card (LetterheadSurface with 4 antique corner flourishes) */}
            <section
              className={`dropzone ${inspection ? "dropzone-compact" : ""} ${
                dragActive ? "dropzone-active" : ""
              }`}
              onDragOver={(e) => {
                e.preventDefault();
                setDragActive(true);
              }}
              onDragLeave={() => setDragActive(false)}
              onDrop={(e) => {
                e.preventDefault();
                setDragActive(false);
                if (e.dataTransfer.files?.length) {
                  void handleLoadFiles(e.dataTransfer.files);
                }
              }}
            >
              <input
                ref={fileInputRef}
                type="file"
                hidden
                accept=".zip,.imazingapp,.json,.bin,application/zip,application/octet-stream"
                onChange={(e) => {
                  if (e.target.files?.length) void handleLoadFiles(e.target.files);
                  e.target.value = "";
                }}
              />
              <input
                ref={looseInputRef}
                type="file"
                hidden
                multiple
                onChange={(e) => {
                  if (e.target.files?.length) void handleLoadFiles(e.target.files);
                  e.target.value = "";
                }}
              />

              <div className="dropzone-content">
                {!inspection && (
                  <div className="dropzone-icon-ring">
                    <IconUpload size={21} />
                  </div>
                )}

                <div style={{ minWidth: 0 }}>
                  <div className="dropzone-title">
                    {inspection
                      ? t("Đổi gói save iOS khác", "Load another iOS save package")
                      : t("Nạp gói save Soul Knight iOS", "Load Soul Knight iOS Save")}
                  </div>
                  <p className={`muted ${inspection ? "small mt-xxs" : "dropzone-lead"}`}>
                    {inspection
                      ? t(
                          `Đang mở: ${inspection.originalFileName} (${inspection.entries.length} tệp)`,
                          `Open: ${inspection.originalFileName} (${inspection.entries.length} files)`
                        )
                      : t(
                          "Hỗ trợ .zip (LiveContainer / Filza / TrollStore), .imazingapp, ZIP đổi đuôi (.json) hoặc nhiều tệp rời (.data + .plist).",
                          "Supports .zip (LiveContainer / Filza / TrollStore), .imazingapp, renamed ZIPs (.json), or loose files (.data + .plist)."
                        )}
                  </p>
                </div>

                <div className="dropzone-actions-stack">
                  <button
                    type="button"
                    className={`btn btn-primary ${inspection ? "btn-sm" : ""}`}
                    disabled={!assets || busy}
                    onClick={() => fileInputRef.current?.click()}
                  >
                    <IconFolderZip size={17} />
                    <span>{t("Chọn gói .zip / .imazingapp", "Choose .zip / .imazingapp")}</span>
                  </button>
                  <button
                    type="button"
                    className={`btn btn-secondary ${inspection ? "btn-sm" : ""}`}
                    disabled={!assets || busy}
                    onClick={() => looseInputRef.current?.click()}
                  >
                    <IconFiles size={17} />
                    <span>
                      {t("Chọn nhiều tệp rời (.data + .plist)", "Choose loose files (.data + .plist)")}
                    </span>
                  </button>
                  {inspection && (
                    <button
                      type="button"
                      className="btn btn-ghost btn-sm"
                      disabled={busy}
                      onClick={handleCloseSession}
                    >
                      <IconRotateCcw size={15} />
                      <span>{t("Đóng phiên hiện tại", "Close current session")}</span>
                    </button>
                  )}
                </div>

                {!inspection && (
                  <div className="dropzone-trust-row">
                    <span className="badge badge-ok">
                      <IconShieldCheck size={13} />
                      <span>{t("Offline 100%", "100% Offline")}</span>
                    </span>
                    <span className="badge badge-gold">
                      <span>{t("Không tải lên mạng", "Zero Uploads")}</span>
                    </span>
                    <span className="badge badge-muted">
                      <span>{t("Bảo vệ 6 mục 8.9.0", "6 Protected Items")}</span>
                    </span>
                  </div>
                )}
              </div>
            </section>

            {/* Desktop Sidebar Navigation Rail + Inspection Summary (when loaded) */}
            {inspection ? (
              <>
                <nav
                  className="rail-nav"
                  aria-label={t("Điều hướng khu vực chỉnh sửa", "Editor section navigation")}
                >
                  <button
                    type="button"
                    className={`rail-nav-btn ${tab === "quick" ? "rail-nav-active" : ""}`}
                    onClick={() => setTab("quick")}
                  >
                    <IconSliders size={16} />
                    <span>{t("Sửa nhanh", "Quick Mod")}</span>
                  </button>
                  <button
                    type="button"
                    className={`rail-nav-btn ${tab === "advanced" ? "rail-nav-active" : ""}`}
                    onClick={() => setTab("advanced")}
                  >
                    <IconCode size={16} />
                    <span>{t("Nâng cao (JSON & Plist)", "Advanced (JSON & Plist)")}</span>
                  </button>
                  <button
                    type="button"
                    className={`rail-nav-btn ${tab === "guide" ? "rail-nav-active" : ""}`}
                    onClick={() => setTab("guide")}
                  >
                    <IconShare size={16} />
                    <span>{t("Chia sẻ & Hướng dẫn", "Share & Guide")}</span>
                  </button>
                </nav>

                <section
                  className={`card card-gold ${
                    inspection.canQuickPatch ? "card-stripe-safe" : "card-stripe-wax"
                  }`}
                >
                  <div className="title-with-icon" style={{ marginBottom: "10px" }}>
                    <span className="icon-badge icon-badge-gold">
                      <IconShieldCheck size={17} />
                    </span>
                    <div>
                      <h2 className="card-title">
                        {t("Thông tin gói save", "Save Package Summary")}
                      </h2>
                      <p className="muted small mt-xxs">
                        {t("Kiểm tra bản 8.9.0 & .plist trước khi sửa.", "Verify 8.9.0 & .plist before patching.")}
                      </p>
                    </div>
                  </div>

                  <div className="summary-stack">
                    <div className="summary-item">
                      <div className="small muted">{t("Phiên bản & Gói ứng dụng", "Edition & Package")}</div>
                      <div className="strong mt-xxs">{editionTitle(inspection.edition, lang)}</div>
                      <div className="mono small muted">{inspection.bundleId || "—"}</div>
                    </div>
                    <div className="summary-item">
                      <div className="small muted">{t("Phiên bản game", "Game Version")}</div>
                      <div className="mt-xs row-gap wrap">
                        <span
                          className={`badge ${
                            inspection.versionStatus === "supported"
                              ? "badge-ok"
                              : inspection.versionStatus === "unsupported"
                                ? "badge-danger"
                                : "badge-warn"
                          }`}
                        >
                          {inspection.gameVersion || t("Không rõ", "Unknown")}
                        </span>
                        <span className="badge badge-muted">
                          {archiveKindLabel(inspection.archiveKind, lang)}
                        </span>
                      </div>
                    </div>
                    <div className="summary-item">
                      <div className="small muted">{t("Tệp PlayerPrefs iOS (.plist)", "iOS PlayerPrefs (.plist)")}</div>
                      <div className="mt-xs">
                        {inspection.hasPlist ? (
                          <span className="badge badge-ok">
                            {t(
                              `Có đủ (${inspection.plistSummary?.format === "binary" ? "bplist00" : "XML"}, ${inspection.plistSummary?.totalKeys} khóa)`,
                              `Ready (${inspection.plistSummary?.format === "binary" ? "bplist00" : "XML"}, ${inspection.plistSummary?.totalKeys} keys)`
                            )}
                          </span>
                        ) : (
                          <span className="badge badge-danger">
                            {t("Thiếu .plist", "Missing .plist")}
                          </span>
                        )}
                      </div>
                    </div>
                  </div>

                  {(lang === "en" ? inspection.warningsEn : inspection.warningsVi).map((w, i) => (
                    <div key={i} className="alert alert-warn mt-sm">
                      <div className="alert-head">
                        <IconAlert size={15} />
                        <span>{t("Lưu ý", "Notice")}</span>
                      </div>
                      <p>{w}</p>
                    </div>
                  ))}

                  {inspection.protectedItemsFound.length > 0 && (
                    <div className="alert alert-warn mt-sm">
                      <div className="alert-head">
                        <IconShieldCheck size={15} />
                        <span>
                          {t(
                            "Phát hiện mục kiểm tra quyền sở hữu 8.9.0:",
                            "Detected server-verified 8.9.0 items:"
                          )}
                        </span>
                      </div>
                      <p className="mono small">{inspection.protectedItemsFound.join(", ")}</p>
                    </div>
                  )}
                </section>
              </>
            ) : (
              <div className="sidebar-about-desktop">
                <AboutCreditsCard lang={lang} />
              </div>
            )}
          </aside>

          {/* RIGHT MAIN CONTENT PANE */}
          <div className="split-content">
            {bootError && (
              <div className="alert alert-danger">
                <div className="alert-head">
                  <IconAlert size={16} />
                  <span>{lang === "en" ? bootError.en : bootError.vi}</span>
                </div>
              </div>
            )}

            {errorMsg && (
              <div className="alert alert-danger">
                <div className="alert-head">
                  <IconAlert size={16} />
                  <span>{lang === "en" ? errorMsg.en : errorMsg.vi}</span>
                </div>
              </div>
            )}

            {statusMsg && (
              <div className="alert alert-ok">
                {lang === "en" ? statusMsg.en : statusMsg.vi}
              </div>
            )}

            {/* Pre-load right pane: 4-Step Workflow Strip + Detailed iOS Guide */}
            {!inspection ? (
              <>
                <section className="workflow-strip" aria-label={t("Quy trình 4 bước", "4-step workflow")}>
                  <div className="workflow-strip-head">
                    <div className="title-with-icon">
                      <span className="icon-badge">
                        <IconLayers size={17} />
                      </span>
                      <div>
                        <h2 className="card-title">
                          {t("Quy trình 4 bước sửa save iOS an toàn", "4-Step Safe iOS Save Workflow")}
                        </h2>
                        <p className="muted small mt-xxs">
                          {t(
                            "Làm theo đúng thứ tự bên dưới để tránh hỏng dữ liệu hoặc thiếu .plist.",
                            "Follow these steps in order to avoid missing .plist or nested folders."
                          )}
                        </p>
                      </div>
                    </div>
                    <span className="badge badge-gold">
                      {t("Miễn phí · Offline 100%", "Free · 100% Offline")}
                    </span>
                  </div>

                  <div className="workflow-grid">
                    {WORKFLOW_STEPS.map((item) => (
                      <div key={item.step} className="workflow-step">
                        <div className="workflow-step-top">
                          <span className="workflow-step-num">
                            {t(`Bước ${item.step}`, `Step ${item.step}`)}
                          </span>
                          <span className="workflow-step-icon">{stepIcon(item.step)}</span>
                        </div>
                        <div className="workflow-step-title">
                          {lang === "en" ? item.titleEn : item.titleVi}
                        </div>
                        <div className="workflow-step-desc">
                          {lang === "en" ? item.descEn : item.descVi}
                        </div>
                      </div>
                    ))}
                  </div>
                </section>

                <OrnateDivider ornate />

                <IosDetailedGuide lang={lang} hideAboutOnDesktop />
              </>
            ) : (
              <>
                {/* Mobile-only horizontal Tabs (Desktop uses sidebar rail-nav) */}
                <nav
                  className="tabs tabs-mobile-only"
                  aria-label={t("Các mục chỉnh sửa", "Editor sections")}
                >
                  <button
                    type="button"
                    className={`tab-btn ${tab === "quick" ? "tab-active" : ""}`}
                    onClick={() => setTab("quick")}
                  >
                    <IconSliders size={16} />
                    <span>{t("Sửa nhanh", "Quick Mod")}</span>
                  </button>
                  <button
                    type="button"
                    className={`tab-btn ${tab === "advanced" ? "tab-active" : ""}`}
                    onClick={() => setTab("advanced")}
                  >
                    <IconCode size={16} />
                    <span>{t("Nâng cao (JSON & Plist)", "Advanced (JSON & Plist)")}</span>
                  </button>
                  <button
                    type="button"
                    className={`tab-btn ${tab === "guide" ? "tab-active" : ""}`}
                    onClick={() => setTab("guide")}
                  >
                    <IconShare size={16} />
                    <span>{t("Chia sẻ & Hướng dẫn", "Share & Guide")}</span>
                  </button>
                </nav>

                {tab === "quick" && assets && (
                  <QuickModTab
                    lang={lang}
                    inspection={inspection}
                    catalog={assets.catalog}
                    plan={plan}
                    preset={preset}
                    preview={preview}
                    busy={busy}
                    lastAppliedFile={lastAppliedFile}
                    onPlanChange={(next, nextPreset) => {
                      setPlan(next);
                      if (nextPreset) setPreset(nextPreset);
                      setPreview(null);
                    }}
                    onSelectUid={handleSelectUid}
                    onPreview={handlePreview}
                    onApplyAndDownload={handleApplyAndDownload}
                    onRedownload={handleRedownload}
                    onResetOriginal={handleResetOriginal}
                  />
                )}

                {tab === "advanced" && sessionRef.current && (
                  <AdvancedTab
                    lang={lang}
                    inspection={inspection}
                    readEntryJson={(path) => sessionRef.current!.read_entry_json(path)}
                    writeEntryJson={(path, newJson) => {
                      const raw = sessionRef.current!.write_entry_json(
                        path,
                        newJson,
                        inspection.selectedUid
                      );
                      refreshInspection(inspection.selectedUid);
                      return JSON.parse(raw) as { syncedPlistKeys: number };
                    }}
                    listPlistEntries={() =>
                      JSON.parse(sessionRef.current!.list_plist_entries()) as PlistEntryView[]
                    }
                    patchPlistKey={(key, valueType, newValue) => {
                      sessionRef.current!.patch_plist_key(key, valueType, newValue);
                      refreshInspection(inspection.selectedUid);
                    }}
                    onDownloadWorkingArchive={handleDownloadWorking}
                    onResetOriginal={handleResetOriginal}
                  />
                )}

                {tab === "guide" && (
                  <ShareAndGuideTab
                    lang={lang}
                    inspection={inspection}
                    sharedMeta={sharedMeta}
                    onExportShared={handleExportShared}
                  />
                )}
              </>
            )}
          </div>
        </div>
      </main>

      <footer className="footer">
        <OrnateDivider ornate />
        <div className="footer-seal-row">
          <KeepsakeSealIcon size={16} />
          <span>npdmVNEditor iOS Web v1.5.3</span>
        </div>
        <div>
          {assets ? <span className="mono">{assets.banner}</span> : "Rust / WebAssembly Core"}
        </div>
        <div>
          © 2026 Nguyễn Phan Đức Mạnh ·{" "}
          <a href="https://github.com/NPDMVN/npdmVNEditor" target="_blank" rel="noreferrer">
            GitHub (NPDMVN)
          </a>{" "}
          ·{" "}
          <a href="https://www.youtube.com/@2ndofSeptember" target="_blank" rel="noreferrer">
            YouTube (@2ndofSeptember)
          </a>
        </div>
        <div className="footer-credit-row">
          <span>
            PolyForm Noncommercial License 1.0.0 ·{" "}
            {t(
              "Người bạn siêu tốt bụng giúp triển khai iOS:",
              "Super kind friend who helped bring this to iOS:"
            )}
          </span>
          <span className="footer-credit-badge">
            <img
              src="./phoebachupi-avatar.jpg"
              alt="@PhoebaChupi"
              className="credit-avatar-sm"
              width={20}
              height={20}
              loading="lazy"
            />
            <span className="mono strong">@PhoebaChupi (GOAT)</span>
          </span>
        </div>
      </footer>
    </div>
  );
};
