import React, { useEffect, useRef, useState } from "react";
import { bi, formatBytes } from "../i18n";
import type { AppLang, IosInspectionResult, PlistEntryView } from "../types";
import {
  IconAlert,
  IconCheck,
  IconCode,
  IconDownload,
  IconEye,
  IconLock,
  IconRotateCcw,
  IconSliders,
  IconSparkles,
} from "./Icons";

interface Props {
  lang: AppLang;
  inspection: IosInspectionResult;
  readEntryJson: (path: string) => string;
  writeEntryJson: (path: string, newJson: string) => { syncedPlistKeys: number };
  listPlistEntries: () => PlistEntryView[];
  patchPlistKey: (key: string, valueType: string, newValue: string) => void;
  onDownloadWorkingArchive: () => void;
  onResetOriginal: () => void;
}

interface BiMessage {
  vi: string;
  en: string;
}

function toBiError(err: unknown, prefixVi?: string, prefixEn?: string): BiMessage {
  const detail = err instanceof Error ? err.message : String(err);
  if (prefixVi && prefixEn) {
    return {
      vi: `${prefixVi}: ${detail}`,
      en: `${prefixEn}: ${detail}`,
    };
  }
  return { vi: detail, en: detail };
}

export const AdvancedTab: React.FC<Props> = ({
  lang,
  inspection,
  readEntryJson,
  writeEntryJson,
  listPlistEntries,
  patchPlistKey,
  onDownloadWorkingArchive,
  onResetOriginal,
}) => {
  const t = (vi: string, en: string) => bi(vi, en, lang);
  const [subMode, setSubMode] = useState<"json" | "plist">("json");

  // JSON editor state
  const jsonEntries = inspection.entries.filter((e) => e.isEditableJson);
  const [selectedPath, setSelectedPath] = useState<string>(jsonEntries[0]?.path || "");
  const [jsonText, setJsonText] = useState<string>("");
  const [jsonError, setJsonError] = useState<BiMessage | null>(null);
  const [jsonStatus, setJsonStatus] = useState<BiMessage | null>(null);
  const [jsonSearch, setJsonSearch] = useState<string>("");

  // Prevent writeEntryJson -> refreshInspection from clearing jsonStatus right after save
  const skipNextReloadRef = useRef<boolean>(false);
  const prevSelectedPathRef = useRef<string>(selectedPath);

  // Plist inspector state
  const [plistEntries, setPlistEntries] = useState<PlistEntryView[]>([]);
  const [plistSearch, setPlistSearch] = useState<string>("");
  const [gameplayOnly, setGameplayOnly] = useState<boolean>(true);
  const [revealedKeys, setRevealedKeys] = useState<Record<string, boolean>>({});
  const [editingKey, setEditingKey] = useState<string | null>(null);
  const [editingVal, setEditingVal] = useState<string>("");
  const [plistStatus, setPlistStatus] = useState<BiMessage | null>(null);
  const [plistError, setPlistError] = useState<BiMessage | null>(null);

  useEffect(() => {
    const first = jsonEntries[0]?.path || "";
    if (!selectedPath || !jsonEntries.some((e) => e.path === selectedPath)) {
      setSelectedPath(first);
    }
  }, [inspection]);

  useEffect(() => {
    const pathChanged = prevSelectedPathRef.current !== selectedPath;
    prevSelectedPathRef.current = selectedPath;

    if (!pathChanged && skipNextReloadRef.current) {
      skipNextReloadRef.current = false;
      return;
    }
    skipNextReloadRef.current = false;

    if (!selectedPath) {
      setJsonText("");
      return;
    }
    try {
      setJsonText(readEntryJson(selectedPath));
      setJsonError(null);
      setJsonStatus(null);
    } catch (e) {
      setJsonError(toBiError(e));
    }
  }, [selectedPath, inspection]);

  const refreshPlist = () => {
    if (!inspection.hasPlist) {
      setPlistEntries([]);
      return;
    }
    try {
      setPlistEntries(listPlistEntries());
      setPlistError(null);
    } catch (e) {
      setPlistError(toBiError(e));
    }
  };

  useEffect(() => {
    if (subMode === "plist") {
      refreshPlist();
    }
  }, [subMode, inspection]);

  const handleBeautify = () => {
    try {
      const parsed = JSON.parse(jsonText);
      setJsonText(JSON.stringify(parsed, null, 2));
      setJsonError(null);
    } catch (e) {
      setJsonError(toBiError(e, "Lỗi cú pháp JSON", "JSON syntax error"));
    }
  };

  const handleSaveJson = () => {
    if (!selectedPath) return;
    skipNextReloadRef.current = true;
    try {
      const res = writeEntryJson(selectedPath, jsonText);
      setJsonError(null);
      setJsonStatus(
        res.syncedPlistKeys > 0
          ? {
              vi: `Đã lưu & xác minh round-trip + đồng bộ ${res.syncedPlistKeys} khóa sang .plist! Bấm "Tải gói hiện tại" để lưu về máy.`,
              en: `Saved & round-trip verified + synced ${res.syncedPlistKeys} keys to .plist! Click "Download current package" to export.`,
            }
          : {
              vi: 'Đã lưu & xác minh round-trip vào phiên làm việc! Bấm "Tải gói hiện tại" để lưu về máy.',
              en: 'Saved & round-trip verified in working session! Click "Download current package" to export.',
            }
      );
    } catch (e) {
      skipNextReloadRef.current = false;
      setJsonError(toBiError(e));
      setJsonStatus(null);
    }
  };

  const handleSavePlistRow = (entry: PlistEntryView) => {
    skipNextReloadRef.current = true;
    const fmtLabel = inspection.plistSummary?.format === "xml" ? "XML" : "bplist00";
    try {
      patchPlistKey(entry.key, entry.valueType, editingVal);
      setEditingKey(null);
      setPlistError(null);
      setPlistStatus({
        vi: `Đã cập nhật khóa "${entry.key}" chuẩn ${fmtLabel}!`,
        en: `Updated key "${entry.key}" in ${fmtLabel} format!`,
      });
      refreshPlist();
    } catch (e) {
      skipNextReloadRef.current = false;
      setPlistError(toBiError(e));
    }
  };

  const handleReset = () => {
    skipNextReloadRef.current = false;
    setEditingKey(null);
    setJsonStatus(null);
    setJsonError(null);
    setPlistStatus(null);
    setPlistError(null);
    onResetOriginal();
  };

  const filteredPlist = plistEntries.filter((e) => {
    if (gameplayOnly && !e.isGameplay) return false;
    if (plistSearch.trim()) {
      const q = plistSearch.trim().toLowerCase();
      return (
        e.key.toLowerCase().includes(q) ||
        (!e.isSensitive && e.displayValue.toLowerCase().includes(q))
      );
    }
    return true;
  });

  const matchCount = jsonSearch.trim()
    ? jsonText.toLowerCase().split(jsonSearch.trim().toLowerCase()).length - 1
    : 0;

  return (
    <div className="stack-lg">
      <div className="row-between wrap">
        <div className="segmented">
          <button
            type="button"
            className={`seg-btn ${subMode === "json" ? "seg-active" : ""}`}
            onClick={() => setSubMode("json")}
          >
            <IconCode size={15} />
            <span>{t(`Tệp JSON (${jsonEntries.length})`, `JSON Files (${jsonEntries.length})`)}</span>
          </button>
          <button
            type="button"
            className={`seg-btn ${subMode === "plist" ? "seg-active" : ""}`}
            disabled={!inspection.hasPlist}
            onClick={() => setSubMode("plist")}
          >
            <IconSliders size={15} />
            <span>
              {t(
                `Apple Plist (${inspection.plistSummary?.totalKeys ?? 0})`,
                `Apple Plist (${inspection.plistSummary?.totalKeys ?? 0})`
              )}
            </span>
          </button>
        </div>

        <div className="row-gap wrap">
          <button type="button" className="btn btn-ghost btn-sm" onClick={handleReset}>
            <IconRotateCcw size={15} />
            <span>{t("Hoàn tác về bản gốc", "Reset to original")}</span>
          </button>
          <button type="button" className="btn btn-primary btn-sm" onClick={onDownloadWorkingArchive}>
            <IconDownload size={15} />
            <span>{t("Tải gói hiện tại", "Download current package")}</span>
          </button>
        </div>
      </div>

      {subMode === "json" ? (
        <section className="card">
          <div className="title-with-icon" style={{ marginBottom: "10px" }}>
            <span className="icon-badge">
              <IconCode size={17} />
            </span>
            <div>
              <h3 className="card-title">{t("Trình sửa JSON giải mã (.data)", "Decrypted JSON Editor (.data)")}</h3>
              <p className="muted small mt-xxs">
                {t(
                  "Chỉnh sửa trực tiếp dữ liệu đã giải mã và xác minh round-trip trước khi đóng gói.",
                  "Edit decrypted save JSON directly with automatic round-trip verification."
                )}
              </p>
            </div>
          </div>

          <div className="row-between wrap">
            <div style={{ flex: "1 1 260px", minWidth: 0 }}>
              <select
                className="select-input"
                value={selectedPath}
                onChange={(e) => setSelectedPath(e.target.value)}
                aria-label={t("Chọn tệp JSON để chỉnh sửa", "Select JSON file to edit")}
              >
                {jsonEntries.map((e) => (
                  <option key={e.path} value={e.path}>
                    {e.name} [{e.codec}] ({formatBytes(e.sizeBytes)})
                  </option>
                ))}
              </select>
            </div>

            <div className="row-gap wrap">
              <button type="button" className="btn btn-ghost btn-sm" onClick={handleBeautify}>
                <IconSparkles size={15} />
                <span>{t("Định dạng đẹp", "Beautify")}</span>
              </button>
              <button
                type="button"
                className="btn btn-primary btn-sm"
                disabled={!selectedPath}
                onClick={handleSaveJson}
              >
                <IconCheck size={15} />
                <span>{t("Lưu tệp này", "Save file")}</span>
              </button>
            </div>
          </div>

          <div className="row-between wrap mt-sm">
            <input
              type="search"
              className="text-input"
              placeholder={t("Tìm từ khóa trong JSON...", "Search keyword in JSON...")}
              value={jsonSearch}
              onChange={(e) => setJsonSearch(e.target.value)}
            />
            {jsonSearch.trim() && (
              <span className="small muted">
                {t(`Tìm thấy ${matchCount} vị trí`, `${matchCount} matches`)}
              </span>
            )}
          </div>

          {jsonError && (
            <div className="alert alert-danger mt-sm">
              <div className="alert-head">
                <IconAlert size={15} />
                <span>{lang === "en" ? jsonError.en : jsonError.vi}</span>
              </div>
            </div>
          )}
          {jsonStatus && (
            <div className="alert alert-ok mt-sm">
              <div className="alert-head">
                <IconCheck size={15} />
                <span>{lang === "en" ? jsonStatus.en : jsonStatus.vi}</span>
              </div>
            </div>
          )}

          <textarea
            className="code-editor mt-sm"
            spellCheck={false}
            value={jsonText}
            onChange={(e) => setJsonText(e.target.value)}
          />
          <p className="muted small mt-sm">
            {t(
              "Mẹo: Khi bạn lưu thay đổi trong game.data, các khóa tương ứng trong tệp .plist iOS sẽ được tự động đồng bộ theo.",
              "Tip: Saving changes to game.data automatically mirrors updated fields into the iOS .plist file."
            )}
          </p>
        </section>
      ) : (
        <section className="card">
          <div className="title-with-icon" style={{ marginBottom: "10px" }}>
            <span className="icon-badge icon-badge-gold">
              <IconSliders size={17} />
            </span>
            <div>
              <h3 className="card-title">{t("Trình kiểm tra & sửa Apple Plist", "Apple Plist Inspector & Editor")}</h3>
              <p className="muted small mt-xxs">
                {t(
                  "Các khóa nhạy cảm về phiên đăng nhập và thiết bị luôn được che mặc định.",
                  "Sensitive session and device keys are masked by default."
                )}
              </p>
            </div>
          </div>

          <div className="row-between wrap">
            <input
              type="search"
              className="text-input"
              placeholder={t(
                "Tìm khóa trong .plist (ví dụ: gems, c0_unlock)...",
                "Search .plist keys (e.g. gems, c0_unlock)..."
              )}
              value={plistSearch}
              onChange={(e) => setPlistSearch(e.target.value)}
            />
            <label className="toggle-label small" style={{ flex: "0 1 auto" }}>
              <input
                type="checkbox"
                checked={gameplayOnly}
                onChange={(e) => setGameplayOnly(e.target.checked)}
              />
              <span>{t("Chỉ hiện khóa gameplay", "Gameplay keys only")}</span>
            </label>
          </div>

          <p className="muted small mt-sm">
            {t(
              `Đang hiển thị ${Math.min(filteredPlist.length, 300)} / ${filteredPlist.length} khóa (định dạng ${inspection.plistSummary?.format === "binary" ? "bplist00 nhị phân" : "XML"}). Các khóa phiên đăng nhập / thiết bị được che mặc định.`,
              `Showing ${Math.min(filteredPlist.length, 300)} / ${filteredPlist.length} keys (${inspection.plistSummary?.format === "binary" ? "binary bplist00" : "XML"}). Sensitive login/device keys are masked by default.`
            )}
          </p>

          {plistError && (
            <div className="alert alert-danger mt-sm">
              <div className="alert-head">
                <IconAlert size={15} />
                <span>{lang === "en" ? plistError.en : plistError.vi}</span>
              </div>
            </div>
          )}
          {plistStatus && (
            <div className="alert alert-ok mt-sm">
              <div className="alert-head">
                <IconCheck size={15} />
                <span>{lang === "en" ? plistStatus.en : plistStatus.vi}</span>
              </div>
            </div>
          )}

          <div className="plist-table mt-sm">
            {filteredPlist.slice(0, 300).map((entry) => {
              const isEditing = editingKey === entry.key;
              const masked = entry.isSensitive && !revealedKeys[entry.key];
              return (
                <div key={entry.key} className="plist-row">
                  <div className="plist-key-col">
                    <div className="mono small strong break-all">{entry.key}</div>
                    <div className="row-gap wrap mt-xs">
                      <span className="badge badge-muted">{entry.valueType}</span>
                      {entry.isGameplay && (
                        <span className="badge badge-ok">{t("Gameplay", "Gameplay")}</span>
                      )}
                      {entry.isSensitive && (
                        <span className="badge badge-warn">
                          <IconLock size={11} />
                          <span>{t("Nhạy cảm", "Sensitive")}</span>
                        </span>
                      )}
                    </div>
                  </div>
                  <div className="plist-val-col">
                    {isEditing ? (
                      <div className="row-gap wrap">
                        <input
                          type="text"
                          className="text-input"
                          style={{ flex: "1 1 160px" }}
                          value={editingVal}
                          onChange={(e) => setEditingVal(e.target.value)}
                        />
                        <button
                          type="button"
                          className="btn btn-primary btn-sm"
                          onClick={() => handleSavePlistRow(entry)}
                        >
                          <IconCheck size={14} />
                          <span>{t("Lưu", "Save")}</span>
                        </button>
                        <button
                          type="button"
                          className="btn btn-ghost btn-sm"
                          onClick={() => setEditingKey(null)}
                        >
                          {t("Hủy", "Cancel")}
                        </button>
                      </div>
                    ) : (
                      <div className="row-between wrap gap-sm">
                        <span className="mono small break-all muted">
                          {masked
                            ? "••••••••••••"
                            : entry.displayValue.length > 90
                              ? `${entry.displayValue.slice(0, 90)}…`
                              : entry.displayValue}
                        </span>
                        <div className="row-gap">
                          {entry.isSensitive && (
                            <button
                              type="button"
                              className="btn btn-ghost btn-sm"
                              onClick={() =>
                                setRevealedKeys((prev) => ({
                                  ...prev,
                                  [entry.key]: !prev[entry.key],
                                }))
                              }
                            >
                              <IconEye size={14} />
                              <span>{masked ? t("Hiện", "Show") : t("Ẩn", "Hide")}</span>
                            </button>
                          )}
                          {entry.editable && !entry.isSensitive && (
                            <button
                              type="button"
                              className="btn btn-ghost btn-sm"
                              onClick={() => {
                                setEditingKey(entry.key);
                                setEditingVal(entry.displayValue);
                              }}
                            >
                              {t("Sửa", "Edit")}
                            </button>
                          )}
                        </div>
                      </div>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        </section>
      )}
    </div>
  );
};
