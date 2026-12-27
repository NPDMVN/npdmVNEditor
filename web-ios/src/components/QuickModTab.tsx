import React, { useEffect, useRef, useState } from "react";
import { bi, formatBytes } from "../i18n";
import {
  cloudSafeDefaults,
  countSelectedOptions,
  emptyPlan,
  noIapSafeDefaults,
  offlineMaxDefaults,
  type AppLang,
  type IosInspectionResult,
  type IosPatchPreview,
  type IosQuickModPlan,
  type ItemCatalog,
  type PresetKind,
} from "../types";
import {
  IconAlert,
  IconBackpack,
  IconCheck,
  IconChevronDown,
  IconDownload,
  IconEye,
  IconFlame,
  IconGem,
  IconLayers,
  IconLock,
  IconRotateCcw,
  IconShieldCheck,
  IconSliders,
  IconSparkles,
  IconSwords,
  IconUser,
} from "./Icons";

interface Props {
  lang: AppLang;
  inspection: IosInspectionResult;
  catalog: ItemCatalog;
  plan: IosQuickModPlan;
  preset: PresetKind;
  preview: IosPatchPreview | null;
  busy: boolean;
  lastAppliedFile: string | null;
  onPlanChange: (next: IosQuickModPlan, nextPreset?: PresetKind) => void;
  onSelectUid: (uid: string) => void;
  onPreview: () => void;
  onApplyAndDownload: () => void;
  onRedownload: () => void;
  onResetOriginal: () => void;
}

export const QuickModTab: React.FC<Props> = ({
  lang,
  inspection,
  catalog,
  plan,
  preset,
  preview,
  busy,
  lastAppliedFile,
  onPlanChange,
  onSelectUid,
  onPreview,
  onApplyAndDownload,
  onRedownload,
  onResetOriginal,
}) => {
  const [showOldUids, setShowOldUids] = useState(false);
  const [showHeroPicker, setShowHeroPicker] = useState(false);
  const [heroFilterText, setHeroFilterText] = useState("");
  const previewRef = useRef<HTMLElement | null>(null);

  useEffect(() => {
    if (preview && previewRef.current) {
      previewRef.current.scrollIntoView({ behavior: "smooth", block: "nearest" });
    }
  }, [preview]);

  const t = (vi: string, en: string) => bi(vi, en, lang);
  const selectedCount = countSelectedOptions(plan);
  const readOnly = !inspection.canQuickPatch;

  const update = (patch: Partial<IosQuickModPlan>) => {
    onPlanChange({ ...plan, ...patch }, "custom");
  };

  const applyPreset = (kind: PresetKind) => {
    const uid = plan.selectedUid || inspection.selectedUid;
    if (kind === "no_iap") onPlanChange(noIapSafeDefaults(uid), "no_iap");
    else if (kind === "cloud") onPlanChange(cloudSafeDefaults(uid), "cloud");
    else if (kind === "max") onPlanChange(offlineMaxDefaults(uid), "max");
    else onPlanChange(emptyPlan(uid), "custom");
  };

  const heroLabel = (key: string) => {
    const entry = catalog.items[key];
    if (!entry) return key;
    return lang === "en" ? entry.nameEn || key : entry.nameVi || key;
  };

  const toggleHero = (key: string) => {
    const exists = plan.selectedHeroes.includes(key);
    const next = exists
      ? plan.selectedHeroes.filter((h) => h !== key)
      : [...plan.selectedHeroes, key];
    update({ selectedHeroes: next });
  };

  const parseIntInput = (raw: string, max: number): number | null => {
    const digits = raw.replace(/\D/g, "");
    if (!digits) return null;
    const n = Number.parseInt(digits, 10);
    if (Number.isNaN(n)) return null;
    return Math.min(Math.max(0, n), max);
  };

  const filteredHeroes = inspection.availableHeroes.filter((key) => {
    if (!heroFilterText.trim()) return true;
    const q = heroFilterText.trim().toLowerCase();
    return key.toLowerCase().includes(q) || heroLabel(key).toLowerCase().includes(q);
  });

  const hasMultipleUids = inspection.availableUids.length > 1;
  const visibleUids = showOldUids
    ? inspection.availableUids
    : inspection.availableUids.filter(
        (u) =>
          u.toLowerCase() === (plan.selectedUid || inspection.selectedUid).toLowerCase()
      );

  const missingCurrency =
    (plan.editGems && plan.gemsValue === null) ||
    (plan.editFishChips && plan.fishChipsValue === null) ||
    (plan.editSeasonCoins && plan.seasonCoinsValue === null) ||
    (plan.editEscapeMoney && plan.escapeMoneyValue === null);

  const overSafeGems = plan.editGems && (plan.gemsValue ?? 0) > 2_000_000;
  const overSafeSeasonCoins = plan.editSeasonCoins && (plan.seasonCoinsValue ?? 0) > 500_000;
  const overSafeEscapeMoney = plan.editEscapeMoney && (plan.escapeMoneyValue ?? 0) > 1_000_000;
  const overSafeMaterialQty = plan.fullMaterials && plan.materialQty > 999;

  return (
    <div className="stack-lg">
      {/* UID selector */}
      <section className="card">
        <div className="row-between wrap">
          <div className="title-with-icon">
            <span className="icon-badge">
              <IconUser size={17} />
            </span>
            <div>
              <h3 className="card-title">{t("Tài khoản (UID) đang chỉnh sửa", "Target Account (UID)")}</h3>
              <p className="muted small mt-xxs">
                {t(
                  "Chỉ ghi đúng tệp của UID đã chọn, giữ nguyên tài khoản khác.",
                  "Only modifies files belonging to the selected UID."
                )}
              </p>
            </div>
          </div>
          {hasMultipleUids && (
            <button
              type="button"
              className="btn btn-ghost btn-sm"
              onClick={() => setShowOldUids((v) => !v)}
            >
              <IconChevronDown size={15} />
              <span>
                {showOldUids
                  ? t("Ẩn UID cũ", "Hide old UIDs")
                  : t(
                      `Hiện UID cũ (${inspection.availableUids.length})`,
                      `Show old UIDs (${inspection.availableUids.length})`
                    )}
              </span>
            </button>
          )}
        </div>
        <div className="chip-row mt-sm">
          {(visibleUids.length > 0 ? visibleUids : [inspection.selectedUid || "default"]).map((u) => {
            const active = u === (plan.selectedUid || inspection.selectedUid);
            const isActiveHint =
              inspection.activeUid && u.toLowerCase() === inspection.activeUid.toLowerCase();
            return (
              <button
                key={u}
                type="button"
                className={`chip ${active ? "chip-active" : ""}`}
                onClick={() => onSelectUid(u)}
              >
                <span className="mono">{u}</span>
                {isActiveHint && (
                  <span className="tag-inline">{t("Đang dùng", "Active")}</span>
                )}
              </button>
            );
          })}
          <span className="badge badge-muted">
            {inspection.preferModernFormat
              ? t("Định dạng mới (.data.new)", "Modern (.data.new)")
              : t("Định dạng Classic (.data)", "Classic (.data)")}
          </span>
        </div>
      </section>

      {/* Read-only blocker if unsupported version or missing plist */}
      {readOnly && (
        <div className="alert alert-danger">
          <div className="alert-head">
            <IconLock size={16} />
            <span>{t("Chế độ chỉ đọc (không thể Sửa nhanh)", "Read-only mode (Quick Mod locked)")}</span>
          </div>
          <p>{lang === "en" ? inspection.blockingReasonEn : inspection.blockingReasonVi}</p>
        </div>
      )}

      {/* Preset selector */}
      <section className={`card ${readOnly ? "dimmed" : ""}`}>
        <div className="row-between wrap">
          <div className="title-with-icon">
            <span className="icon-badge icon-badge-gold">
              <IconSparkles size={17} />
            </span>
            <div>
              <h3 className="card-title">{t("Chọn nhanh cấu hình", "Quick Presets")}</h3>
              <p className="muted small mt-xxs">
                {t(
                  "Bộ cấu hình dựng sẵn khớp chuẩn Soul Knight 8.9.0",
                  "Pre-tuned loadouts matching Soul Knight 8.9.0 invariants"
                )}
              </p>
            </div>
          </div>
          <button
            type="button"
            className="btn btn-ghost btn-sm"
            disabled={readOnly}
            onClick={() => onPlanChange(emptyPlan(plan.selectedUid), "custom")}
          >
            <IconRotateCcw size={14} />
            <span>{t("Bỏ chọn hết", "Clear all")}</span>
          </button>
        </div>
        <div className="preset-grid mt-sm">
          <button
            type="button"
            disabled={readOnly}
            className={`preset-card ${preset === "no_iap" ? "preset-active" : ""}`}
            onClick={() => applyPreset("no_iap")}
          >
            <div className="preset-name">
              <span className="inline-icon-text">
                <IconShieldCheck size={15} />
                <span>{t("No-IAP An toàn", "No-IAP Safe")}</span>
              </span>
              {preset === "no_iap" && (
                <span className="badge badge-ok">
                  <IconCheck size={12} />
                </span>
              )}
            </div>
            <div className="preset-desc">
              {t(
                "Không mở tướng/kỹ năng/thú nạp; 300k Đá quý, 80k Xu mùa, x200 nguyên liệu, x50 hạt giống/phiếu.",
                "Skips paid heroes/skills/pets; 300k Gems, 80k Season Coins, x200 materials, x50 seeds/tickets."
              )}
            </div>
          </button>
          <button
            type="button"
            disabled={readOnly}
            className={`preset-card ${preset === "cloud" ? "preset-active" : ""}`}
            onClick={() => applyPreset("cloud")}
          >
            <div className="preset-name">
              <span className="inline-icon-text">
                <IconSparkles size={15} />
                <span>{t("Chuẩn Cloud (Khuyên dùng)", "Cloud-Safe (Recommended)")}</span>
              </span>
              <span className="badge badge-gold">{t("Đề xuất", "Top Pick")}</span>
            </div>
            <div className="preset-desc">
              {t(
                "Đã test thực tế Soul Knight 8.9.0 trên iOS: Full tướng Lv.7, skin, kỹ năng, 500k Đá quý, Bàn Rèn 1.083 vũ khí, bảo vệ 6 mục 8.9.0, giữ Cá khô.",
                "Field-verified on Soul Knight 8.9.0 (iOS): All heroes Lv.7, skins, skills, 500k Gems, 1,083 Forge weapons, 6 protected items skipped, Fish Chips untouched."
              )}
            </div>
          </button>
          <button
            type="button"
            disabled={readOnly}
            className={`preset-card ${preset === "max" ? "preset-active" : ""}`}
            onClick={() => applyPreset("max")}
          >
            <div className="preset-name">
              <span className="inline-icon-text">
                <IconFlame size={15} />
                <span>{t("Tối đa an toàn", "Safe Max")}</span>
              </span>
              {preset === "max" && (
                <span className="badge badge-ok">
                  <IconCheck size={12} />
                </span>
              )}
            </div>
            <div className="preset-desc">
              {t(
                "2M Đá quý, 500k Xu mùa, 1M Tiền Đảo Điên + mở rộng Túi/Kho Đảo Điên (70/320/2), vẫn giữ Cá khô & bảo vệ 6 mục 8.9.0.",
                "2M Gems, 500k Season Coins, 1M Escape Money + expanded Escape storage (70/320/2); Fish Chips & 6 protected items remain safe."
              )}
            </div>
          </button>
        </div>
      </section>

      {/* Group 1: Heroes, Skins, Skills & Lobby */}
      <section className={`card ${readOnly ? "dimmed" : ""}`}>
        <div className="title-with-icon">
          <span className="icon-badge">
            <IconUser size={17} />
          </span>
          <div>
            <h3 className="card-title">
              {t("1. Tướng, Skin, Kỹ năng & Phòng chờ", "1. Heroes, Skins, Skills & Lobby")}
            </h3>
            {!inspection.canPatchGameData && (
              <p className="muted small mt-xxs">
                {t(
                  "Cần tệp .plist hợp lệ để mở khóa nhóm game.data",
                  "Valid .plist required to modify game.data options"
                )}
              </p>
            )}
          </div>
        </div>
        <div className="toggle-list mt-sm">
          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly || !inspection.canPatchGameData}
              checked={plan.unlockHeroes}
              onChange={(e) => update({ unlockHeroes: e.target.checked })}
            />
            <span>
              <strong>{t("Mở khóa toàn bộ tướng", "Unlock all heroes")}</strong>
              <small className="muted"> ({inspection.availableHeroes.length || 42})</small>
            </span>
          </label>

          <div className="toggle-item toggle-with-input">
            <label className="toggle-label">
              <input
                type="checkbox"
                disabled={readOnly || !inspection.canPatchGameData}
                checked={plan.maxHeroLevels}
                onChange={(e) => update({ maxHeroLevels: e.target.checked })}
              />
              <span>
                <strong>{t("Nâng cấp tướng tối đa", "Upgrade hero levels")}</strong>
                <small className="muted"> (1–7)</small>
              </span>
            </label>
            <input
              type="number"
              className="num-input num-sm"
              min={1}
              max={7}
              disabled={readOnly || !plan.maxHeroLevels}
              value={plan.heroLevelTarget}
              onFocus={(e) => e.currentTarget.select()}
              onChange={(e) =>
                update({
                  heroLevelTarget: Math.min(7, Math.max(1, Number(e.target.value) || 7)),
                })
              }
            />
          </div>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly || !inspection.canPatchGameData}
              checked={plan.unlockSkins}
              onChange={(e) => update({ unlockSkins: e.target.checked })}
            />
            <span>
              <strong>{t("Mở khóa Skin nhân vật", "Unlock character skins")}</strong>
            </span>
          </label>

          {plan.unlockSkins && (
            <div className="sub-options">
              <label className="toggle-item">
                <input
                  type="checkbox"
                  disabled={readOnly}
                  checked={plan.gemSkinsOnly}
                  onChange={(e) => update({ gemSkinsOnly: e.target.checked })}
                />
                <span>{t("Chỉ mở skin mua bằng Đá quý", "Gem-purchasable skins only")}</span>
              </label>
              <label className="toggle-item">
                <input
                  type="checkbox"
                  disabled={readOnly}
                  checked={plan.skipRestrictedSkins}
                  onChange={(e) => update({ skipRestrictedSkins: e.target.checked })}
                />
                <span>{t("Bỏ qua skin nạp / sự kiện đặc biệt", "Skip paid / restricted skins")}</span>
              </label>
            </div>
          )}

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly || !inspection.canPatchGameData}
              checked={plan.unlockSkills}
              onChange={(e) => update({ unlockSkills: e.target.checked })}
            />
            <span>
              <strong>{t("Mở khóa toàn bộ kỹ năng tướng", "Unlock all hero skills")}</strong>
            </span>
          </label>

          {inspection.availableHeroes.length > 0 && (
            <div className="hero-picker-box">
              <div className="row-between">
                <span className="small muted">
                  {plan.selectedHeroes.length === 0
                    ? t("Phạm vi áp dụng: Tất cả tướng", "Scope: All heroes")
                    : t(
                        `Chỉ áp dụng cho ${plan.selectedHeroes.length} tướng đã chọn`,
                        `Scoped to ${plan.selectedHeroes.length} selected heroes`
                      )}
                </span>
                <div className="row-gap wrap">
                  {plan.selectedHeroes.length > 0 && (
                    <button
                      type="button"
                      className="btn btn-ghost btn-sm"
                      onClick={() => update({ selectedHeroes: [] })}
                    >
                      {t("Chọn tất cả", "All heroes")}
                    </button>
                  )}
                  <button
                    type="button"
                    className="btn btn-ghost btn-sm"
                    disabled={readOnly}
                    onClick={() => setShowHeroPicker((v) => !v)}
                  >
                    <IconSliders size={14} />
                    <span>
                      {showHeroPicker
                        ? t("Thu gọn danh sách tướng", "Hide hero filter")
                        : t("Lọc chọn từng tướng", "Pick specific heroes")}
                    </span>
                  </button>
                </div>
              </div>
              {showHeroPicker && (
                <div className="mt-sm">
                  <input
                    type="search"
                    className="text-input"
                    placeholder={t("Tìm tên tướng...", "Search heroes...")}
                    value={heroFilterText}
                    onChange={(e) => setHeroFilterText(e.target.value)}
                  />
                  <div className="hero-grid mt-sm">
                    {filteredHeroes.map((h) => {
                      const picked = plan.selectedHeroes.includes(h);
                      return (
                        <button
                          key={h}
                          type="button"
                          className={`chip chip-sm ${picked ? "chip-active" : ""}`}
                          onClick={() => toggleHero(h)}
                        >
                          {heroLabel(h)}
                        </button>
                      );
                    })}
                  </div>
                </div>
              )}
            </div>
          )}

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly || !inspection.canPatchGameData}
              checked={plan.unlockPets}
              onChange={(e) => update({ unlockPets: e.target.checked })}
            />
            <span>
              <strong>{t("Mở khóa thú cưng", "Unlock pets")}</strong>
              <small className="muted">
                {" "}
                ({plan.skipProtectedOwnershipItems
                  ? `${Math.max(0, inspection.availablePetsCount - 1)}/${inspection.availablePetsCount}`
                  : inspection.availablePetsCount})
              </small>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly || !inspection.canPatchGameData}
              checked={plan.enableRebornCard}
              onChange={(e) => update({ enableRebornCard: e.target.checked })}
            />
            <span>
              <strong>{t("Mở Thẻ Hồi Sinh vĩnh viễn", "Enable permanent Revival Card")}</strong>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly || !inspection.canPatchGameData}
              checked={plan.maxRoomObjects}
              onChange={(e) => update({ maxRoomObjects: e.target.checked })}
            />
            <span>
              <strong>{t("Nâng cấp tối đa 5 đồ phòng chờ", "Max out all 5 lobby furniture items")}</strong>
            </span>
          </label>
        </div>
      </section>

      {/* Group 2: Currencies */}
      <section className={`card ${readOnly ? "dimmed" : ""}`}>
        <div className="title-with-icon">
          <span className="icon-badge icon-badge-gold">
            <IconGem size={17} />
          </span>
          <div>
            <h3 className="card-title">{t("2. Tiền tệ", "2. Currencies")}</h3>
            <p className="muted small mt-xxs">
              {t(
                "Giữ trong ngưỡng khuyến nghị để đồng bộ Cloud Save mượt mà",
                "Stay within recommended caps for smooth Cloud Save sync"
              )}
            </p>
          </div>
        </div>
        <div className="toggle-list mt-sm">
          <div className="toggle-item toggle-with-input">
            <label className="toggle-label">
              <input
                type="checkbox"
                disabled={readOnly || !inspection.canPatchGameData}
                checked={plan.editGems}
                onChange={(e) => update({ editGems: e.target.checked })}
              />
              <span>
                <strong>{t("Đá quý (Gems)", "Gems")}</strong>
                <small className="muted"> {t("Khuyên ≤ 2.000.000", "Safe ≤ 2,000,000")}</small>
              </span>
            </label>
            <input
              type="text"
              inputMode="numeric"
              className="num-input"
              disabled={readOnly || !plan.editGems}
              value={plan.gemsValue ?? ""}
              onChange={(e) => update({ gemsValue: parseIntInput(e.target.value, 99_999_999) })}
            />
          </div>

          <div className="toggle-item toggle-with-input">
            <label className="toggle-label">
              <input
                type="checkbox"
                disabled={readOnly}
                checked={plan.editSeasonCoins}
                onChange={(e) => update({ editSeasonCoins: e.target.checked })}
              />
              <span>
                <strong>{t("Xu Mùa giải", "Season Coins")}</strong>
                <small className="muted"> {t("Khuyên ≤ 500.000", "Safe ≤ 500,000")}</small>
              </span>
            </label>
            <input
              type="text"
              inputMode="numeric"
              className="num-input"
              disabled={readOnly || !plan.editSeasonCoins}
              value={plan.seasonCoinsValue ?? ""}
              onChange={(e) =>
                update({ seasonCoinsValue: parseIntInput(e.target.value, 99_999_999) })
              }
            />
          </div>

          <div className="toggle-item toggle-with-input">
            <label className="toggle-label">
              <input
                type="checkbox"
                disabled={readOnly}
                checked={plan.editEscapeMoney}
                onChange={(e) => update({ editEscapeMoney: e.target.checked })}
              />
              <span>
                <strong>{t("Tiền Sắt Đảo Điên", "Escape Iron Money")}</strong>
                <small className="muted"> {t("Khuyên ≤ 1.000.000", "Safe ≤ 1,000,000")}</small>
              </span>
            </label>
            <input
              type="text"
              inputMode="numeric"
              className="num-input"
              disabled={readOnly || !plan.editEscapeMoney}
              value={plan.escapeMoneyValue ?? ""}
              onChange={(e) =>
                update({ escapeMoneyValue: parseIntInput(e.target.value, 99_999_999) })
              }
            />
          </div>

          {(overSafeGems || overSafeSeasonCoins || overSafeEscapeMoney) && (
            <div className="alert alert-warn">
              <div className="alert-head">
                <IconAlert size={15} />
                <span>{t("Vượt ngưỡng an toàn Cloud khuyến nghị", "Exceeds recommended Cloud-safe cap")}</span>
              </div>
              <p>
                {t(
                  "Ngưỡng khuyến nghị: Đá quý ≤ 2.000.000 · Xu Mùa giải ≤ 500.000 · Tiền Đảo Điên ≤ 1.000.000.",
                  "Recommended caps: Gems ≤ 2,000,000 · Season Coins ≤ 500,000 · Escape Iron Money ≤ 1,000,000."
                )}
              </p>
            </div>
          )}

          <div className="toggle-item toggle-with-input">
            <label className="toggle-label">
              <input
                type="checkbox"
                disabled={readOnly}
                checked={plan.editFishChips}
                onChange={(e) => update({ editFishChips: e.target.checked })}
              />
              <span>
                <strong>{t("Cá khô (Fish Chips)", "Fish Chips")}</strong>
                <small className="muted">
                  {" "}
                  {t(
                    `Hiện có: ${inspection.localFishChips ?? "?"} · Nên tắt khi dùng Cloud`,
                    `Current: ${inspection.localFishChips ?? "?"} · Keep off for Cloud`
                  )}
                </small>
              </span>
            </label>
            <input
              type="text"
              inputMode="numeric"
              className="num-input"
              disabled={readOnly || !plan.editFishChips}
              value={plan.fishChipsValue ?? ""}
              onChange={(e) => update({ fishChipsValue: parseIntInput(e.target.value, 999_999) })}
            />
          </div>

          {plan.editFishChips && (
            <div className="alert alert-danger">
              <div className="alert-head">
                <IconAlert size={15} />
                <span>{t("Cảnh báo tiền nạp (Cá khô)", "Paid Currency Warning (Fish Chips)")}</span>
              </div>
              <p>
                {t(
                  "Cá khô là tiền nạp. Trình sửa chỉ ghi tệp trên máy; số dư trên máy chủ có thể khác. Khuyến nghị giữ nguyên Cá khô nếu bạn định tải Cloud Save.",
                  "Fish Chips are a paid currency. This editor only changes local files; server balance may differ. Leave Fish Chips unchanged if using Cloud Save."
                )}
              </p>
            </div>
          )}
        </div>
      </section>

      {/* Group 3: Inventory */}
      <section className={`card ${readOnly ? "dimmed" : ""}`}>
        <div className="title-with-icon">
          <span className="icon-badge">
            <IconBackpack size={17} />
          </span>
          <div>
            <h3 className="card-title">{t("3. Kho đồ, Bản vẽ & Trang bị", "3. Inventory, Blueprints & Gear")}</h3>
            <p className="muted small mt-xxs">
              {t(
                "Nguyên liệu, bản vẽ chế tạo, hạt giống, phiếu, thần thoại & trang sức",
                "Materials, blueprints, garden seeds, vouchers, mythical weapons & jewelry"
              )}
            </p>
          </div>
        </div>
        <div className="toggle-list mt-sm">
          <div className="toggle-item toggle-with-input">
            <label className="toggle-label">
              <input
                type="checkbox"
                disabled={readOnly}
                checked={plan.fullMaterials}
                onChange={(e) => update({ fullMaterials: e.target.checked })}
              />
              <span>
                <strong>{t("149 Nguyên liệu, Mảnh & Băng nhạc", "149 Materials, Fragments & Tapes")}</strong>
                <small className="muted">
                  {" "}
                  {t("(khuyên ≤ 999 · không chạm Cá khô)", "(safe ≤ 999 · never touches Fish Chips)")}
                </small>
              </span>
            </label>
            <input
              type="number"
              className="num-input num-sm"
              min={1}
              max={99999}
              disabled={readOnly || !plan.fullMaterials}
              value={plan.materialQty}
              onFocus={(e) => e.currentTarget.select()}
              onChange={(e) =>
                update({ materialQty: Math.max(1, Math.min(99999, Number(e.target.value) || 500)) })
              }
            />
          </div>

          {overSafeMaterialQty && (
            <div className="alert alert-warn">
              <div className="alert-head">
                <IconAlert size={15} />
                <span>{t("Số lượng nguyên liệu > 999", "Material quantity > 999")}</span>
              </div>
              <p>
                {t(
                  "Mức khuyên dùng an toàn cho nguyên liệu thông thường là ≤ 999 (mặc định 500).",
                  "Recommended safe quantity for bulk materials is ≤ 999 (default 500)."
                )}
              </p>
            </div>
          )}

          <div className="toggle-item toggle-with-input">
            <label className="toggle-label">
              <input
                type="checkbox"
                disabled={readOnly}
                checked={plan.fullSeeds}
                onChange={(e) => update({ fullSeeds: e.target.checked })}
              />
              <span>
                <strong>{t("47 Hạt giống vườn", "47 Garden Seeds")}</strong>
              </span>
            </label>
            <input
              type="number"
              className="num-input num-sm"
              min={1}
              max={9999}
              disabled={readOnly || !plan.fullSeeds}
              value={plan.seedQty}
              onFocus={(e) => e.currentTarget.select()}
              onChange={(e) =>
                update({ seedQty: Math.max(1, Math.min(9999, Number(e.target.value) || 99)) })
              }
            />
          </div>

          <div className="toggle-item toggle-with-input">
            <label className="toggle-label">
              <input
                type="checkbox"
                disabled={readOnly}
                checked={plan.fullTickets}
                onChange={(e) => update({ fullTickets: e.target.checked })}
              />
              <span>
                <strong>{t("229 Phiếu & Vé đặc biệt", "229 Vouchers & Special Tickets")}</strong>
              </span>
            </label>
            <input
              type="number"
              className="num-input num-sm"
              min={1}
              max={9999}
              disabled={readOnly || !plan.fullTickets}
              value={plan.ticketQty}
              onFocus={(e) => e.currentTarget.select()}
              onChange={(e) =>
                update({ ticketQty: Math.max(1, Math.min(9999, Number(e.target.value) || 99)) })
              }
            />
          </div>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.fullBlueprints}
              onChange={(e) => update({ fullBlueprints: e.target.checked })}
            />
            <span>
              <strong>{t("Mở khóa đủ 294 Bản vẽ (8.9.0)", "Unlock all 294 Blueprints (8.9.0)")}</strong>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.unlockGardenAndMoto}
              onChange={(e) => update({ unlockGardenAndMoto: e.target.checked })}
            />
            <span>
              <strong>{t("Mở 6 Ô Vườn, Xe máy & 3 Tay trần", "Unlock 6 Garden Plots, Motorcycle & 3 Bare-hand Styles")}</strong>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.fullMythicWeapons}
              onChange={(e) => update({ fullMythicWeapons: e.target.checked })}
            />
            <span>
              <strong>{t("28 Vũ khí Thần thoại cấp 3", "28 Level 3 Mythical Weapons")}</strong>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.fullJewelry}
              onChange={(e) => update({ fullJewelry: e.target.checked })}
            />
            <span>
              <strong>{t("15 Trang sức (độ bền 100)", "15 Jewelry pieces (100 durability)")}</strong>
            </span>
          </label>
        </div>
      </section>

      {/* Group 4: Forge, Weapon Evolutions & Game Modes */}
      <section className={`card ${readOnly ? "dimmed" : ""}`}>
        <div className="title-with-icon">
          <span className="icon-badge icon-badge-gold">
            <IconSwords size={17} />
          </span>
          <div>
            <h3 className="card-title">
              {t("4. Bàn Rèn, Tiến hóa & Các chế độ chơi", "4. Forge Table, Evolutions & Modes")}
            </h3>
            <p className="muted small mt-xxs">
              {t(
                "Bàn Rèn 1.083 vũ khí, 190 tiến hóa, Đảo Điên & Đấu trường Quái vật",
                "1,083 Forge weapons, 190 evolutions, Escape Mode & Monster Rise"
              )}
            </p>
          </div>
        </div>
        <div className="toggle-list mt-sm">
          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.unlockAllForgeWeapons}
              onChange={(e) => update({ unlockAllForgeWeapons: e.target.checked })}
            />
            <span>
              <strong>{t("Mở Bàn Rèn & Sổ tay 1.083 vũ khí (8.9.0)", "Unlock Forge Table & Cellar — 1,083 weapons (8.9.0)")}</strong>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.fullWeaponEvolutions}
              onChange={(e) => update({ fullWeaponEvolutions: e.target.checked })}
            />
            <span>
              <strong>{t("190 Tiến hóa & Skin vũ khí (8.9.0)", "190 Weapon Evolutions & Skins (8.9.0)")}</strong>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.fullSeasonChipsAndSkills}
              onChange={(e) => update({ fullSeasonChipsAndSkills: e.target.checked })}
            />
            <span>
              <strong>{t("20 Chip mùa giải Lv.10 & 5 Kỹ năng", "20 Lv.10 Season Chips & 5 Skills")}</strong>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.unlockAllGameModes}
              onChange={(e) => update({ unlockAllGameModes: e.target.checked })}
            />
            <span>
              <strong>{t("Mở toàn bộ chế độ (Badass, Cõi Hư Không, Boss Rush, Ma trận...)", "Unlock all modes (Badass, Void, Boss Rush, Matrix...)")}</strong>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.unlockEscapeMapsAndBase}
              onChange={(e) => update({ unlockEscapeMapsAndBase: e.target.checked })}
            />
            <span>
              <strong>{t("Đảo Điên: 6 bản đồ, 4 trụ, 41 tướng, 2 NPC, 7 công trình, 22 nâng cấp", "Escape: 6 maps, 4 beacons, 41 heroes, 2 NPCs, 7 buildings, 22 upgrades")}</strong>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.unlockEscapeCraftBlueprints}
              onChange={(e) => update({ unlockEscapeCraftBlueprints: e.target.checked })}
            />
            <span>
              <strong>{t("Đảo Điên: 83 Bản vẽ chế tạo Workshop", "Escape: 83 Workshop Crafting Blueprints")}</strong>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.expandEscapeStorage}
              onChange={(e) => update({ expandEscapeStorage: e.target.checked })}
            />
            <span>
              <strong>{t("Mở rộng Túi/Kho/Két Đảo Điên (70 / 320 / 2)", "Expand Escape Bag/Warehouse/Safe (70 / 320 / 2)")}</strong>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.fullMonsterRise}
              onChange={(e) => update({ fullMonsterRise: e.target.checked })}
            />
            <span>
              <strong>{t("Đấu trường Quái vật: 25 Quái, 35 Ấn ký, 28 Màn chơi", "Monster Rise: 25 Monsters, 35 Emblems, 28 Stages")}</strong>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.fullKillEffects}
              onChange={(e) => update({ fullKillEffects: e.target.checked })}
            />
            <span>
              <strong>
                {t(
                  `Hiệu ứng tiêu diệt (${plan.skipProtectedOwnershipItems ? "9 mục an toàn 0–8" : "đủ 11 mục 0–10"})`,
                  `Kill Effects (${plan.skipProtectedOwnershipItems ? "9 safe effects 0–8" : "all 11 effects 0–10"})`
                )}
              </strong>
            </span>
          </label>
        </div>
      </section>

      {/* Safety options */}
      <section className={`card ${readOnly ? "dimmed" : ""}`}>
        <div className="title-with-icon">
          <span className="icon-badge">
            <IconShieldCheck size={17} />
          </span>
          <div>
            <h3 className="card-title">{t("5. Tùy chọn an toàn 8.9.0", "5. Safety Options (8.9.0)")}</h3>
            <p className="muted small mt-xxs">
              {t(
                "Tự động bảo vệ các mục xác thực trực tuyến trên bản 8.9.0",
                "Automatically guards server-verified 8.9.0 ownership items"
              )}
            </p>
          </div>
        </div>
        <div className="toggle-list mt-sm">
          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.skipProtectedOwnershipItems}
              onChange={(e) => update({ skipProtectedOwnershipItems: e.target.checked })}
            />
            <span>
              <strong>
                {t(
                  "Bảo vệ 6 vật phẩm kiểm tra quyền sở hữu 8.9.0 (Khuyên bật)",
                  "Protect 6 server-verified 8.9.0 items (Recommended)"
                )}
              </strong>
              <small className="muted block">
                {t(
                  "Tự động bỏ qua: AiGirl skin #10, thú cưng MuscleReindeer, hiệu ứng tiêu diệt #9–10, skin vũ khí weapon_012_s_1 và weapon_300_s_1.",
                  "Automatically skips: AiGirl skin #10, MuscleReindeer pet, kill effects #9–10, weapon skins weapon_012_s_1 & weapon_300_s_1."
                )}
              </small>
            </span>
          </label>

          <label className="toggle-item">
            <input
              type="checkbox"
              disabled={readOnly}
              checked={plan.autoCreateMissingModeFiles}
              onChange={(e) => update({ autoCreateMissingModeFiles: e.target.checked })}
            />
            <span>
              <strong>
                {t(
                  "Tự tạo tệp chế độ chơi còn thiếu (Đảo Điên / Quái vật / Hiệu ứng)",
                  "Auto-create missing mode files (Escape / Monster Rise / Misc)"
                )}
              </strong>
            </span>
          </label>
        </div>
      </section>

      {/* Action Bar */}
      <div className="action-bar">
        <div className="action-meta">
          <span className="inline-icon-text">
            <IconLayers size={15} />
            <span>{t(`Đã chọn ${selectedCount} mục`, `${selectedCount} options selected`)}</span>
          </span>
          {missingCurrency && (
            <span className="text-danger">
              {" "}
              · {t("Vui lòng nhập đủ giá trị tiền tệ", "Please enter all enabled currency values")}
            </span>
          )}
        </div>
        <div className="row-gap wrap">
          <button
            type="button"
            className="btn btn-secondary"
            disabled={readOnly || busy || selectedCount === 0 || missingCurrency}
            onClick={onPreview}
          >
            <IconEye size={16} />
            <span>{t("Xem trước thay đổi", "Preview changes")}</span>
          </button>
          <button
            type="button"
            className="btn btn-primary"
            disabled={readOnly || busy || selectedCount === 0 || missingCurrency}
            onClick={onApplyAndDownload}
          >
            <IconDownload size={16} />
            <span>
              {busy
                ? t("Đang xử lý & xác minh...", "Processing & verifying...")
                : t("Áp dụng & Tải gói đã sửa", "Apply & Download Edited Package")}
            </span>
          </button>
        </div>
      </div>

      {/* Preview / Result panel */}
      {preview && (
        <section ref={previewRef} className="card card-highlight">
          <div className="row-between wrap">
            <div className="title-with-icon">
              <span className="icon-badge icon-badge-gold">
                <IconShieldCheck size={17} />
              </span>
              <div>
                <h3 className="card-title">
                  {t("Xem trước & Kiểm tra an toàn Cloud", "Preview & Cloud Safety Check")}
                </h3>
                <p className="muted small mt-xxs">
                  {t("Tệp đầu ra:", "Output file:")} <span className="mono">{preview.outputFileName}</span>
                  {" · "}
                  {t(
                    `${preview.changes.length} tệp sẽ cập nhật (${preview.plistUpdatedKeysCount} khóa .plist)`,
                    `${preview.changes.length} files to update (${preview.plistUpdatedKeysCount} .plist keys)`
                  )}
                </p>
              </div>
            </div>
            {lastAppliedFile && (
              <div className="row-gap wrap">
                <button type="button" className="btn btn-primary btn-sm" onClick={onRedownload}>
                  <IconDownload size={15} />
                  <span>{t("Tải lại tệp vừa xuất", "Download again")}</span>
                </button>
                <button type="button" className="btn btn-ghost btn-sm" onClick={onResetOriginal}>
                  <IconRotateCcw size={15} />
                  <span>{t("Hoàn tác về bản gốc", "Reset to original")}</span>
                </button>
              </div>
            )}
          </div>

          {(lang === "en" ? preview.safety.highRiskEn : preview.safety.highRiskVi).map((msg, i) => (
            <div key={`hr-${i}`} className="alert alert-danger mt-sm">
              <div className="alert-head">
                <IconAlert size={15} />
                <span>{msg}</span>
              </div>
            </div>
          ))}
          {(lang === "en" ? preview.safety.mediumEn : preview.safety.mediumVi).map((msg, i) => (
            <div key={`mr-${i}`} className="alert alert-warn mt-sm">
              <div className="alert-head">
                <IconAlert size={15} />
                <span>{msg}</span>
              </div>
            </div>
          ))}
          {(lang === "en" ? preview.safety.protectionsEn : preview.safety.protectionsVi).map(
            (msg, i) => (
              <div key={`pr-${i}`} className="alert alert-ok mt-sm">
                <div className="alert-head">
                  <IconCheck size={15} />
                  <span>{msg}</span>
                </div>
              </div>
            )
          )}

          <div className="change-list mt-sm">
            {preview.changes.map((c) => (
              <div key={c.path} className="change-row">
                <div>
                  <div className="mono small strong break-all">{c.path}</div>
                  <div className="muted small">{lang === "en" ? c.summaryEn : c.summaryVi}</div>
                </div>
                <div className="change-meta">
                  <span className="badge badge-muted">{c.codec}</span>
                  <span className="small muted">
                    {c.createdNew
                      ? t(`Mới (${formatBytes(c.newSize)})`, `New (${formatBytes(c.newSize)})`)
                      : `${formatBytes(c.origSize)} → ${formatBytes(c.newSize)}`}
                  </span>
                </div>
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
};
