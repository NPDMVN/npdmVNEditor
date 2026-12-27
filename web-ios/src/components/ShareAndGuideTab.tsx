import React from "react";
import { bi } from "../i18n";
import type { AppLang, IosInspectionResult, SharedExportMeta } from "../types";
import { IconCheck, IconShare, IconShieldCheck } from "./Icons";
import { IosDetailedGuide } from "./IosDetailedGuide";

interface Props {
  lang: AppLang;
  inspection: IosInspectionResult | null;
  sharedMeta: SharedExportMeta | null;
  onExportShared: () => void;
}

export const ShareAndGuideTab: React.FC<Props> = ({
  lang,
  inspection,
  sharedMeta,
  onExportShared,
}) => {
  const t = (vi: string, en: string) => bi(vi, en, lang);

  return (
    <div className="stack-lg">
      {/* Anonymized Share Export: ONLY rendered when a save package is loaded */}
      {inspection !== null && (
        <section className="card">
          <div className="title-with-icon">
            <span className="icon-badge icon-badge-gold">
              <IconShare size={17} />
            </span>
            <div>
              <h3 className="card-title">
                {t("Xuất bản chia sẻ ẩn danh (Sanitized)", "Export Anonymized Share Package")}
              </h3>
              <p className="muted small mt-xxs">
                {t(
                  "Tạo gói .zip sạch chỉ chứa đúng UID đang chọn để chia sẻ cho người khác mà không lộ tài khoản: tự động xóa sạch phiên đăng nhập (SdkSessionCache, SdkUserCache, UsedAccounts, email, token, ID thiết bị) trong .plist và đổi UID sang SHARED (*_SHARED_.data và khóa SHARED_*).",
                  "Creates a clean .zip for the selected UID only so you can share safely: automatically strips login sessions (SdkSessionCache, SdkUserCache, UsedAccounts, email, token, device IDs) from .plist and renames the UID to SHARED (*_SHARED_.data and SHARED_* keys)."
                )}
              </p>
            </div>
          </div>

          <div className="row-gap wrap mt-sm">
            <button
              type="button"
              className="btn btn-primary"
              onClick={onExportShared}
            >
              <IconShieldCheck size={16} />
              <span>{t("Xuất gói chia sẻ ẩn danh (.zip)", "Export Anonymized Share (.zip)")}</span>
            </button>
          </div>

          {sharedMeta && (
            <div className="alert alert-ok mt-sm">
              <div className="alert-head">
                <IconCheck size={16} />
                <span>{t("Đã tạo gói chia sẻ sạch:", "Clean share package created:")}</span>
                <span className="mono">{sharedMeta.outputFileName}</span>
              </div>
              <p className="small mt-xs">
                {t(
                  `Gồm ${sharedMeta.includedFiles.length} tệp · Đã xóa ${sharedMeta.removedPlistKeysCount} khóa tài khoản/thiết bị trong .plist · Đã lọc ${sharedMeta.strippedJsonKeysCount} tệp JSON.`,
                  `Included ${sharedMeta.includedFiles.length} files · Removed ${sharedMeta.removedPlistKeysCount} account/device keys from .plist · Cleaned ${sharedMeta.strippedJsonKeysCount} JSON files.`
                )}
              </p>
            </div>
          )}
        </section>
      )}

      {/* Full iOS Detailed Guide + About, License & Credits */}
      <IosDetailedGuide lang={lang} />
    </div>
  );
};
