import React, { useState } from "react";
import { bi } from "../i18n";
import type { AppLang } from "../types";
import {
  IconAlert,
  IconBook,
  IconCheck,
  IconChevronDown,
  IconCloud,
  IconFolderZip,
  IconRotateCcw,
  IconShieldCheck,
  IconSparkles,
} from "./Icons";

interface Props {
  lang: AppLang;
  hideAboutOnDesktop?: boolean;
}

const CHECKLIST_STORAGE_KEY = "npdm_ios_guide_checklist_v1";

export const AboutCreditsCard: React.FC<{ lang: AppLang }> = ({ lang }) => {
  const t = (vi: string, en: string) => bi(vi, en, lang);
  return (
    <section className="card card-stripe-wax">
      <div className="title-with-icon">
        <span className="icon-badge">
          <IconSparkles size={17} />
        </span>
        <div>
          <h3 className="card-title">
            {t("Giới thiệu, Bản quyền & Ghi công", "About, License & Credits")}
          </h3>
          <p className="muted small mt-xxs">
            {t(
              "Mã nguồn mở phi thương mại · Offline 100%",
              "Open-source noncommercial · 100% Offline"
            )}
          </p>
        </div>
      </div>
      <div className="stack-xs small mt-sm">
        <p style={{ margin: 0 }}>
          <strong>{t("Tác giả:", "Author:")}</strong> Nguyễn Phan Đức Mạnh ·{" "}
          <a href="https://github.com/NPDMVN/npdmVNEditor" target="_blank" rel="noreferrer">
            GitHub (NPDMVN)
          </a>{" "}
          ·{" "}
          <a href="https://www.youtube.com/@2ndofSeptember" target="_blank" rel="noreferrer">
            YouTube (@2ndofSeptember)
          </a>
        </p>
        <div className="credit-spotlight">
          <img
            src="./phoebachupi-avatar.jpg"
            alt="@PhoebaChupi"
            className="credit-avatar"
            width={46}
            height={46}
            loading="lazy"
          />
          <div className="credit-meta">
            <div className="credit-label">
              {t(
                "Ghi công người bạn siêu tốt bụng đã giúp mình triển khai cho nền tảng iOS",
                "Special thanks to the super kind friend who helped bring this to iOS"
              )}
            </div>
            <span className="credit-pill mono">@PhoebaChupi (GOAT)</span>
          </div>
        </div>
        <p style={{ margin: 0 }}>
          <strong>{t("Giấy phép:", "License:")}</strong> PolyForm Noncommercial License 1.0.0{" "}
          {t(
            "(miễn phí cho mục đích phi thương mại, bắt buộc giữ ghi công tác giả).",
            "(free for noncommercial use, attribution required)."
          )}
        </p>
        <p className="muted" style={{ margin: 0 }}>
          {t(
            "Cam kết: Phần mềm gốc miễn phí 100%, không mã độc, không quảng cáo, chạy hoàn toàn offline trong trình duyệt và không thu thập hay tải tệp save của bạn lên bất kỳ máy chủ nào. Luôn tự sao lưu trước khi chỉnh sửa; tác giả không chịu trách nhiệm nếu tài khoản bị xử lý hoặc dùng bản đóng gói lại từ bên thứ ba.",
            "Commitment: 100% free, no malware, no ads, runs entirely offline in your browser and never uploads or collects your save files. Always keep a personal backup before editing; the author is not responsible for account actions or third-party repacks."
          )}
        </p>
      </div>
    </section>
  );
};

export const IosDetailedGuide: React.FC<Props> = ({ lang, hideAboutOnDesktop = false }) => {
  const t = (vi: string, en: string) => bi(vi, en, lang);
  const [stepFilter, setStepFilter] = useState<number | "all">("all");

  const [checkedSteps, setCheckedSteps] = useState<Record<number, boolean>>(() => {
    try {
      const raw = localStorage.getItem(CHECKLIST_STORAGE_KEY);
      return raw ? (JSON.parse(raw) as Record<number, boolean>) : {};
    } catch {
      return {};
    }
  });

  const toggleCheck = (step: number) => {
    setCheckedSteps((prev) => {
      const next = { ...prev, [step]: !prev[step] };
      try {
        localStorage.setItem(CHECKLIST_STORAGE_KEY, JSON.stringify(next));
      } catch {
        // Ignore storage errors in private browsing
      }
      return next;
    });
  };

  const resetChecklist = () => {
    setCheckedSteps({});
    try {
      localStorage.removeItem(CHECKLIST_STORAGE_KEY);
    } catch {
      // Ignore storage errors
    }
  };

  const completedCount = [1, 2, 3, 4, 5].filter((k) => checkedSteps[k]).length;

  return (
    <div className="stack-lg">
      {/* Detailed iPhone Files + LiveContainer Walkthrough */}
      <section className="card guide-hero-card card-stripe-gold">
        <div className="row-between wrap gap-sm">
          <div className="title-with-icon">
            <span className="icon-badge icon-badge-gold">
              <IconBook size={18} />
            </span>
            <div>
              <h2 className="card-title card-title-lg">
                {t(
                  "Hướng dẫn chi tiết cho iOS (Ứng dụng Tệp & LiveContainer)",
                  "Detailed iOS Walkthrough (Files App & LiveContainer)"
                )}
              </h2>
              <p className="muted small mt-xxs">
                {t(
                  "Phương án chính: SideStore + LiveContainer — Đã kiểm chứng thực tế với Soul Knight 8.9.0 trên iOS (Không cần Jailbreak)",
                  "Primary Method: SideStore + LiveContainer — Field-tested with Soul Knight 8.9.0 on iOS (No Jailbreak Required)"
                )}
              </p>
            </div>
          </div>

          <div className="row-gap wrap">
            <span className="badge badge-ok">
              <IconShieldCheck size={13} />
              <span>{t("Khuyên dùng · Soul Knight 8.9.0", "Recommended · Soul Knight 8.9.0")}</span>
            </span>
            <span className="badge badge-gold">
              {t(`Tiến độ của bạn: ${completedCount}/5`, `Your progress: ${completedCount}/5`)}
            </span>
            {completedCount > 0 && (
              <button type="button" className="btn btn-ghost btn-xs" onClick={resetChecklist}>
                <IconRotateCcw size={13} />
                <span>{t("Đặt lại tick", "Reset")}</span>
              </button>
            )}
          </div>
        </div>

        {/* Step 0: Prerequisites */}
        <div className="prereq-banner mt-md">
          <div className="strong small prereq-title">
            <IconShieldCheck size={16} />
            <span>
              {t(
                "Điều kiện cần kiểm tra trước khi bắt đầu (SideStore + LiveContainer)",
                "Before you begin — Quick check (SideStore + LiveContainer)"
              )}
            </span>
          </div>
          <ul className="compact-list mt-xs">
            <li>
              {t(
                "Game Soul Knight trên iOS phải đang ở đúng phiên bản 8.9.0 (khác phiên bản web sẽ tự khóa ở chế độ chỉ đọc để tránh hỏng save).",
                "Soul Knight on iOS must be version 8.9.0 (other versions are automatically locked to read-only to protect your save)."
              )}
            </li>
            <li>
              {t(
                "Phương án chính (Không cần Jailbreak): Cài Soul Knight qua SideStore + LiveContainer, đăng nhập bằng tài khoản ChillyRoom (Email) rồi bấm vào hẳn Sảnh chính (Living Room) một lần để game tạo đủ tệp .data và tệp .plist. (Filza / TrollStore / Jailbreak hoặc iMazing là phương án thay thế ở mục thu gọn bên dưới).",
                "Primary method (No Jailbreak): Run Soul Knight inside SideStore + LiveContainer, sign in with your ChillyRoom Email account, and enter the Living Room once so the game generates all .data and .plist files. (Filza / TrollStore / Jailbreak and iMazing are listed as Alternative Methods below)."
              )}
            </li>
            <li>
              {t(
                "Luôn vuốt tắt hẳn Soul Knight khỏi màn hình đa nhiệm trước khi nén hoặc chép đè tệp.",
                "Always fully force-close Soul Knight from the App Switcher before compressing or overwriting any file."
              )}
            </li>
          </ul>
        </div>

        {/* Step jump / filter MemoryChips */}
        <div className="guide-step-filter mt-md">
          <button
            type="button"
            className={`chip chip-sm ${stepFilter === "all" ? "chip-active" : ""}`}
            onClick={() => setStepFilter("all")}
          >
            {t("Tất cả 5 bước", "All 5 steps")}
          </button>
          {[
            { id: 1, vi: "B1 · Thư mục", en: "S1 · Folders" },
            { id: 2, vi: "B2 · Nén .zip", en: "S2 · Zip" },
            { id: 3, vi: "B3 · Sửa Safari", en: "S3 · Patch" },
            { id: 4, vi: "B4 · Thay thế", en: "S4 · Replace" },
            { id: 5, vi: "B5 · Cloud Save", en: "S5 · Cloud" },
          ].map((s) => (
            <button
              key={s.id}
              type="button"
              className={`chip chip-sm ${stepFilter === s.id ? "chip-active" : ""}`}
              onClick={() => setStepFilter(s.id)}
            >
              {lang === "en" ? s.en : s.vi}
            </button>
          ))}
        </div>

        {/* Interactive 5-step detailed walkthrough */}
        <div className="walkthrough-list mt-md">
          {/* STEP 1 */}
          {(stepFilter === "all" || stepFilter === 1) && (
          <article className={`walk-step ${checkedSteps[1] ? "walk-step-done" : ""}`}>
            <div className="walk-step-header">
              <button
                type="button"
                className={`step-check-btn ${checkedSteps[1] ? "step-check-active" : ""}`}
                onClick={() => toggleCheck(1)}
                aria-label={t("Đánh dấu xong Bước 1", "Mark Step 1 done")}
              >
                {checkedSteps[1] ? <IconCheck size={14} /> : "1"}
              </button>
              <div className="walk-step-heading">
                <h3>
                  {t(
                    "Bước 1: Mở đúng thư mục dữ liệu Soul Knight trong ứng dụng Tệp (Files)",
                    "Step 1: Locate the Soul Knight data folder in the iPhone Files app"
                  )}
                </h3>
                <p className="muted small">
                  {t(
                    "Dùng ứng dụng Tệp (Files) có sẵn trên iPhone/iPad cùng LiveContainer — không cần kết nối máy tính.",
                    "Use Apple's built-in Files app on your iPhone/iPad with LiveContainer — no PC needed."
                  )}
                </p>
              </div>
            </div>

            <div className="walk-step-body">
              <div className="path-breadcrumbs">
                <span className="crumb">{t("Tệp (Files)", "Files")}</span>
                <span className="crumb-sep">›</span>
                <span className="crumb">{t("Trên iPhone của tôi", "On My iPhone")}</span>
                <span className="crumb-sep">›</span>
                <span className="crumb">LiveContainer</span>
                <span className="crumb-sep">›</span>
                <span className="crumb">Data</span>
                <span className="crumb-sep">›</span>
                <span className="crumb">Application</span>
                <span className="crumb-sep">›</span>
                <span className="crumb crumb-accent">
                  {t("[Thư mục Soul Knight]", "[Soul Knight Folder]")}
                </span>
              </div>

              <p className="small muted mt-xs">
                {t(
                  "Mẹo nhận biết: Nếu trong thư mục Application có nhiều thư mục tên mã ngẫu nhiên (UUID), hãy mở từng thư mục và kiểm tra bên trong Library/Preferences/. Thư mục nào có tệp com.ChillyRoom.DungeonShooter.plist (hoặc .ios.vn.plist) thì đó chính là thư mục của Soul Knight.",
                  "Tip: If Application contains multiple random UUID folders, open each and check Library/Preferences/. Whichever folder contains com.ChillyRoom.DungeonShooter.plist (or .ios.vn.plist) is your Soul Knight folder."
                )}
              </p>

              {/* Visual Folder Tree */}
              <div className="folder-tree-box mt-sm">
                <div className="folder-tree-title">
                  <IconFolderZip size={15} />
                  <span>
                    {t(
                      "Sơ đồ thư mục chuẩn của Soul Knight iOS (Documents + Library)",
                      "Standard Soul Knight iOS Folder Layout (Documents + Library)"
                    )}
                  </span>
                </div>
                <pre className="folder-tree-code">{`[Soul Knight Folder]/
├── Documents/                                 ${t("← Chọn thư mục này (8 tệp .data)", "← Select this folder (8 .data files)")}
│   ├── game.data                              ${t("(Tướng, Skin, Kỹ năng, Thú cưng, Đá quý)", "(Heroes, Skins, Skills, Pets, Gems)")}
│   ├── item_data_<UID>_.data                  ${t("(Nguyên liệu, Bản vẽ, Hạt giống, Phiếu)", "(Materials, Blueprints, Seeds, Tickets)")}
│   ├── weapon_evolution_data_<UID>_.data      ${t("(Tiến hóa & Skin vũ khí)", "(Weapon Evolutions & Skins)")}
│   ├── statistic_<UID>_.data                  ${t("(Bàn Rèn 1.083 vũ khí & Sổ tay)", "(1,083 Forge Weapons & Cellar)")}
│   ├── season_data_<UID>_.data                ${t("(Xu Mùa giải, Chip & Kỹ năng mùa)", "(Season Coins, Chips & Skills)")}
│   ├── escape_season_data_<UID>_.data         ${t("(Chế độ Đảo Điên / Escape)*", "(Escape Mode Progress)*")}
│   ├── monsrise_data_<UID>_.data              ${t("(Đấu trường Quái vật)*", "(Monster Rise)*")}
│   └── misc_data_<UID>_.data                  ${t("(Hiệu ứng tiêu diệt)*", "(Kill Effects)*")}
│
└── Library/                                   ${t("← Chọn KÈM thư mục này (chứa .plist)", "← ALSO select this folder (contains .plist)")}
    └── Preferences/
        └── com.ChillyRoom.DungeonShooter.plist  ${t("(Bản VN: ...DungeonShooter.ios.vn.plist)", "(VN Edition: ...DungeonShooter.ios.vn.plist)")}`}</pre>
              </div>

              <div className="stack-xs mt-xs small muted">
                <div>
                  <strong className="strong">* {t("Lưu ý 3 tệp chế độ chơi:", "Note on the 3 mode files:")}</strong>{" "}
                  {t(
                    "Nếu tài khoản mới chưa từng mở chế độ Đảo Điên, Đấu trường Quái vật hay Hiệu ứng tiêu diệt thì có thể chưa thấy sẵn escape_season_data, monsrise_data, misc_data — công cụ sẽ tự động tạo mới khi bạn bật tùy chọn tương ứng.",
                    "If a fresh account has never opened Escape, Monster Rise, or Kill Effects, escape_season_data, monsrise_data, and misc_data may not exist yet — the editor automatically creates them when enabled."
                  )}
                </div>
                <div>
                  <strong className="strong">{t("Đuôi .data.new (OpenRijTest):", ".data.new files (OpenRijTest):")}</strong>{" "}
                  {t(
                    "Với tài khoản Soul Knight 8.9.0 trên iOS bật OpenRijTest, các tệp shard theo UID có thể mang đuôi .data.new (ví dụ item_data_<UID>_.data.new). Đây là định dạng hợp lệ trên 8.9.0 và được công cụ tự động nhận diện, giải mã & đóng gói đúng chuẩn.",
                    "On Soul Knight 8.9.0 iOS accounts with OpenRijTest enabled, UID shard files may use the .data.new extension (e.g., item_data_<UID>_.data.new). This is completely normal on 8.9.0 and handled automatically."
                  )}
                </div>
              </div>
            </div>
          </article>
          )}

          {/* STEP 2 */}
          {(stepFilter === "all" || stepFilter === 2) && (
          <article className={`walk-step ${checkedSteps[2] ? "walk-step-done" : ""}`}>
            <div className="walk-step-header">
              <button
                type="button"
                className={`step-check-btn ${checkedSteps[2] ? "step-check-active" : ""}`}
                onClick={() => toggleCheck(2)}
                aria-label={t("Đánh dấu xong Bước 2", "Mark Step 2 done")}
              >
                {checkedSteps[2] ? <IconCheck size={14} /> : "2"}
              </button>
              <div className="walk-step-heading">
                <h3>
                  {t(
                    "Bước 2: Nén 2 thư mục thành .zip và giữ 1 bản sao lưu gốc",
                    "Step 2: Compress both folders into a .zip and save a backup"
                  )}
                </h3>
                <p className="muted small">
                  {t(
                    "Nén cùng lúc cả Documents và Library để không bao giờ bị thiếu tệp .plist.",
                    "Zip both Documents and Library together so the .plist file is never missed."
                  )}
                </p>
              </div>
            </div>

            <div className="walk-step-body">
              <ol className="substep-list">
                <li>
                  {t(
                    "Đứng ngay trong thư mục Soul Knight (nơi thấy Documents, Library, SystemData, LCContainerInfo.plist, tmp).",
                    "Stay at the root of the Soul Knight folder (where Documents, Library, SystemData, LCContainerInfo.plist, and tmp are visible)."
                  )}
                </li>
                <li>
                  {t(
                    "Bấm nút ba chấm (•••) ở góc trên bên phải → chọn Chọn (Select).",
                    "Tap the three-dot button (•••) at the top-right → tap Select."
                  )}
                </li>
                <li>
                  {t(
                    "Chạm chọn tích đúng 2 thư mục: Documents và Library (không cần chọn SystemData, LCContainerInfo.plist hay tmp).",
                    "Tap to select ONLY the 2 folders: Documents and Library (leave SystemData, LCContainerInfo.plist, and tmp unselected)."
                  )}
                </li>
                <li>
                  {t(
                    "Bấm nút ba chấm (•••) ở góc dưới bên phải → chọn Nén (Compress). iPhone sẽ tạo ra tệp Archive.zip.",
                    "Tap the three-dot button (•••) at the bottom-right → tap Compress. iOS creates Archive.zip."
                  )}
                </li>
                <li>
                  <strong>{t("Đổi tên giữ bản dự phòng:", "Rename to keep a backup:")}</strong>{" "}
                  {t(
                    "Nhấn giữ Archive.zip → Đổi tên (Rename) thành Backup.zip và giữ nguyên ngay trong thư mục đó (có thể sao chép thêm 1 bản ra iCloud Drive nếu muốn). Lúc cần khôi phục gốc, chỉ cần chạm 1 lần vào Backup.zip.",
                    "Long-press Archive.zip → Rename it to Backup.zip and keep it right there (or copy an extra backup to iCloud Drive). To restore later, just tap Backup.zip."
                  )}
                </li>
              </ol>
            </div>
          </article>
          )}

          {/* STEP 3 */}
          {(stepFilter === "all" || stepFilter === 3) && (
          <article className={`walk-step ${checkedSteps[3] ? "walk-step-done" : ""}`}>
            <div className="walk-step-header">
              <button
                type="button"
                className={`step-check-btn ${checkedSteps[3] ? "step-check-active" : ""}`}
                onClick={() => toggleCheck(3)}
                aria-label={t("Đánh dấu xong Bước 3", "Mark Step 3 done")}
              >
                {checkedSteps[3] ? <IconCheck size={14} /> : "3"}
              </button>
              <div className="walk-step-heading">
                <h3>
                  {t(
                    "Bước 3: Nạp Backup.zip lên Safari, chỉnh sửa và tải gói .zip đã sửa",
                    "Step 3: Load Backup.zip in Safari, customize, and download the edited .zip"
                  )}
                </h3>
                <p className="muted small">
                  {t(
                    "Toàn bộ giải mã & mã hóa diễn ra ngay trong Safari — tệp không rời khỏi iPhone của bạn.",
                    "All decryption & encryption runs locally inside Safari — your files never leave your iPhone."
                  )}
                </p>
              </div>
            </div>

            <div className="walk-step-body">
              <ol className="substep-list">
                <li>
                  {t(
                    "Kéo lên ô nạp tệp → bấm Chọn gói .zip / .imazingapp → chọn Chọn tệp (Choose Files) → đi vào thư mục Soul Knight và chọn Backup.zip.",
                    "Scroll to the loader box → tap Choose .zip / .imazingapp → tap Choose Files → browse to your Soul Knight folder and pick Backup.zip."
                  )}
                </li>
                <li>
                  {t(
                    "Kiểm tra khung tóm tắt báo đủ phiên bản 8.9.0, trạng thái .plist là Có đủ (bplist00) và đúng UID tài khoản đang chơi.",
                    "Verify the summary shows version 8.9.0, .plist status Ready (bplist00), and your active account UID."
                  )}
                </li>
                <li>
                  {t(
                    "Chọn gói Chuẩn Cloud (Khuyên dùng) hoặc tự tick các mục bạn muốn → bấm Xem trước thay đổi → bấm Áp dụng & Tải gói đã sửa.",
                    "Select Cloud-Safe (Recommended) or customize your options → tap Preview changes → tap Apply & Download Edited Package."
                  )}
                </li>
                <li>
                  {t(
                    "Safari sẽ lưu tệp SoulKnight_iOS_<UID>_8.9.0_Edited.zip vào mục Tải về (Downloads) trong ứng dụng Tệp.",
                    "Safari saves SoulKnight_iOS_<UID>_8.9.0_Edited.zip into the Downloads folder inside the Files app."
                  )}
                </li>
              </ol>
            </div>
          </article>
          )}

          {/* STEP 4 */}
          {(stepFilter === "all" || stepFilter === 4) && (
          <article className={`walk-step ${checkedSteps[4] ? "walk-step-done" : ""}`}>
            <div className="walk-step-header">
              <button
                type="button"
                className={`step-check-btn ${checkedSteps[4] ? "step-check-active" : ""}`}
                onClick={() => toggleCheck(4)}
                aria-label={t("Đánh dấu xong Bước 4", "Mark Step 4 done")}
              >
                {checkedSteps[4] ? <IconCheck size={14} /> : "4"}
              </button>
              <div className="walk-step-heading">
                <h3>
                  {t(
                    "Bước 4: Xóa bản cũ & Di chuyển (Move) thư mục đã sửa vào LiveContainer",
                    "Step 4: Delete old folders & Move the edited folders into LiveContainer"
                  )}
                </h3>
                <p className="muted small">
                  {t(
                    "Cách nhanh, chuẩn nhất trên ứng dụng Tệp iPhone — không bao giờ bị lồng thư mục Documents/Documents/.",
                    "Fastest and cleanest method in the iPhone Files app — completely prevents nested Documents/Documents/ folders."
                  )}
                </p>
              </div>
            </div>

            <div className="walk-step-body">
              <ol className="substep-list">
                <li>
                  {t(
                    "Kiểm tra chắc chắn Soul Knight đã được vuốt tắt hẳn khỏi đa nhiệm và tệp Backup.zip dự phòng vẫn nằm an toàn trong thư mục Soul Knight.",
                    "Make sure Soul Knight is completely force-closed and your Backup.zip safety copy is safely stored in the Soul Knight folder."
                  )}
                </li>
                <li>
                  <strong>{t("Xóa 2 thư mục gốc cũ:", "Delete the 2 old folders:")}</strong>{" "}
                  {t(
                    "Trong thư mục Soul Knight (LiveContainer → Data → Application → [UUID]), bấm ••• → Chọn (Select) → tick Documents và Library cũ → bấm biểu tượng Thùng rác (Xóa / Delete). Giữ nguyên Backup.zip, LCContainerInfo.plist, SystemData và tmp.",
                    "Inside the Soul Knight folder (LiveContainer → Data → Application → [UUID]), tap ••• → Select → select the old Documents and Library → tap the Trash icon (Delete). Keep Backup.zip, LCContainerInfo.plist, SystemData, and tmp untouched."
                  )}
                </li>
                <li>
                  <strong>{t("Giải nén gói đã sửa:", "Unzip the edited package:")}</strong>{" "}
                  {t(
                    "Mở mục Tải về (Downloads) → chạm 1 lần vào tệp SoulKnight_iOS_..._Edited.zip để iPhone tự giải nén ra một thư mục mới → mở thư mục đó sẽ thấy 2 thư mục Documents và Library mới.",
                    "Open Downloads → tap SoulKnight_iOS_..._Edited.zip once so iOS extracts it into a new folder → open it to see the new Documents and Library folders."
                  )}
                </li>
                <li>
                  <strong>{t("Di chuyển (Move) vào lại LiveContainer:", "Move back into LiveContainer:")}</strong>{" "}
                  {t(
                    "Bấm ••• → Chọn (Select) → tick cả 2 thư mục Documents và Library mới → bấm biểu tượng Thư mục có mũi tên (Di chuyển / Move) ở thanh dưới cùng → điều hướng về đúng thư mục Soul Knight trong LiveContainer → bấm Di chuyển (Move).",
                    "Tap ••• → Select → select BOTH new Documents and Library folders → tap the Move icon on the bottom bar → navigate back to your Soul Knight folder in LiveContainer → tap Move."
                  )}
                </li>
              </ol>

              {/* DO vs DON'T comparison box */}
              <div className="compare-grid mt-sm">
                <div className="compare-box compare-do">
                  <div className="compare-head">
                    <IconCheck size={15} />
                    <span>{t("LÀM ĐÚNG (Khuyên làm)", "DO THIS (Correct)")}</span>
                  </div>
                  <ul className="compact-list mt-xs">
                    <li>
                      {t(
                        "Giữ nguyên Backup.zip, LCContainerInfo.plist, SystemData và tmp; chỉ xóa Documents + Library cũ rồi Move 2 thư mục mới vào đúng thư mục gốc Soul Knight.",
                        "Keep Backup.zip, LCContainerInfo.plist, SystemData, and tmp; only delete the old Documents + Library, then Move the 2 new folders into the Soul Knight root folder."
                      )}
                    </li>
                    <li>
                      {t(
                        "Nếu chép đè thủ công mà không xóa trước: dán 8 tệp .data vào bên trong Documents/ và dán tệp .plist vào bên trong Library/Preferences/.",
                        "If overwriting manually without deleting first: paste the 8 .data files inside Documents/ and the .plist inside Library/Preferences/."
                      )}
                    </li>
                  </ul>
                </div>

                <div className="compare-box compare-dont">
                  <div className="compare-head">
                    <IconAlert size={15} />
                    <span>{t("TRÁNH LÀM (Hay gây lỗi)", "AVOID THIS (Common mistake)")}</span>
                  </div>
                  <ul className="compact-list mt-xs">
                    <li>
                      {t(
                        "KHÔNG dán/di chuyển thư mục Documents mới vào BÊN TRONG thư mục Documents cũ (sẽ tạo Documents/Documents/game.data khiến game không nhận!).",
                        "Do NOT paste/move the new Documents folder INSIDE an existing Documents folder (creates nested Documents/Documents/game.data which the game ignores!)."
                      )}
                    </li>
                    <li>
                      {t(
                        "KHÔNG xóa LCContainerInfo.plist hay Backup.zip trong thư mục ứng dụng của LiveContainer.",
                        "Do NOT delete LCContainerInfo.plist or Backup.zip inside LiveContainer's app folder."
                      )}
                    </li>
                  </ul>
                </div>
              </div>
            </div>
          </article>
          )}

          {/* STEP 5 */}
          {(stepFilter === "all" || stepFilter === 5) && (
          <article className={`walk-step ${checkedSteps[5] ? "walk-step-done" : ""}`}>
            <div className="walk-step-header">
              <button
                type="button"
                className={`step-check-btn ${checkedSteps[5] ? "step-check-active" : ""}`}
                onClick={() => toggleCheck(5)}
                aria-label={t("Đánh dấu xong Bước 5", "Mark Step 5 done")}
              >
                {checkedSteps[5] ? <IconCheck size={14} /> : "5"}
              </button>
              <div className="walk-step-heading">
                <h3>
                  {t(
                    "Bước 5: Mở game kiểm tra & Lưu lên iOS Cloud Save",
                    "Step 5: Launch the game & Upload to iOS Cloud Save"
                  )}
                </h3>
                <p className="muted small">
                  {t(
                    "Đồng bộ an toàn lên đám mây iOS (có thể lấy lại trên bản App Store chính chủ).",
                    "Sync safely to iOS Cloud Save (you can retrieve it on the official App Store build)."
                  )}
                </p>
              </div>
            </div>

            <div className="walk-step-body">
              <ol className="substep-list">
                <li>
                  <span className="inline-icon-text">
                    <IconCloud size={15} />{" "}
                    {t(
                      "Mở lại Soul Knight trong LiveContainer → ngay tại màn hình chính, chạm biểu tượng Đám mây (Cloud Save) để kiểm tra nhanh 500k Đá quý, Xu mùa giải, nhân vật & nguyên liệu → bấm Tải lên tiến trình (Upload Progress) đến khi hiện Progress uploaded successfully.",
                      "Reopen Soul Knight in LiveContainer → right on the title screen, tap the Cloud Save icon to see your 500k Gems, Season Coins, heroes & materials → tap Upload Progress until Progress uploaded successfully appears."
                    )}
                  </span>
                </li>
                <li>
                  {t(
                    "Bấm vào Sảnh chính (Living Room) kiểm tra đủ tướng, skin, kỹ năng, thú cưng, cửa hàng và Bàn Rèn (Forge Table).",
                    "Enter the Living Room to verify all heroes, skins, skills, pets, Shop, and Forge Table."
                  )}
                </li>
                <li>
                  {t(
                    "Sau khi tải lên Cloud thành công, bạn có thể mở bản Soul Knight tải từ App Store chính chủ, đăng nhập đúng tài khoản ChillyRoom đó rồi bấm Tải về tiến trình (Retrieve Progress).",
                    "Once Cloud upload succeeds, you can open the official App Store Soul Knight, sign into the same ChillyRoom account, and tap Retrieve Progress."
                  )}
                </li>
              </ol>
            </div>
          </article>
          )}
        </div>

        {/* Collapsible Troubleshooting & Alternative Methods */}
        <div className="details-group mt-md">
          <details className="details-box">
            <summary>
              <span className="inline-icon-text">
                <IconChevronDown size={15} />
                <span>
                  {t(
                    "Xử lý nhanh 3 lỗi hay gặp nhất (Thiếu .plist / Đồ không đổi / Tách 4 vùng Cloud)",
                    "Quick Troubleshooting (Missing .plist / Unchanged items / 4 Cloud regions)"
                  )}
                </span>
              </span>
            </summary>
            <div className="faq-list mt-sm">
              <div>
                <strong>
                  {t(
                    '1. Web báo "Thiếu .plist" nên không bấm Sửa nhanh được:',
                    '1. "Missing .plist" blocks Quick Mod:'
                  )}
                </strong>
                <p className="small muted mt-xxs">
                  {t(
                    "Do lúc nén ở Bước 2 bạn chỉ chọn mỗi thư mục Documents mà quên chọn kèm thư mục Library (chứa Library/Preferences/com.ChillyRoom.DungeonShooter.plist). Hãy nén lại cả Documents và Library.",
                    "This happens when only Documents was zipped without Library (which contains Library/Preferences/com.ChillyRoom.DungeonShooter.plist). Re-zip both folders together."
                  )}
                </p>
              </div>
              <div>
                <strong>
                  {t(
                    "2. Chép đè xong mở game vẫn thấy dữ liệu cũ:",
                    "2. Game still shows old progress after copying back:"
                  )}
                </strong>
                <p className="small muted mt-xxs">
                  {t(
                    "Kiểm tra 2 nguyên nhân: (a) Chưa vuốt tắt hẳn Soul Knight trước khi dán nên game ghi đè ngược lại; (b) Dán nhầm tạo thành thư mục lồng Documents/Documents/ thay vì thay thế các tệp .data / .data.new bên trong Documents/.",
                    "Check two things: (a) Soul Knight was not force-closed before pasting, causing it to overwrite files back; (b) The Documents folder was pasted inside Documents/ (creating Documents/Documents/) instead of replacing the .data / .data.new files."
                  )}
                </p>
              </div>
              <div>
                <strong>
                  {t(
                    "3. Khác biệt 4 vùng Cloud Save (Android vs iOS & Quốc tế vs VN):",
                    "3. Separate 4 Cloud Save regions (Android vs iOS & Global vs VN):"
                  )}
                </strong>
                <p className="small muted mt-xxs">
                  {t(
                    "ChillyRoom tách riêng 4 máy chủ Cloud Save (Android Quốc tế, Android VN, iOS Quốc tế và iOS VN). File đã sửa bằng trang web này chỉ dùng để đồng bộ lên đúng vùng iOS của tài khoản đó.",
                    "ChillyRoom separates Cloud Save across 4 regions (Android Global, Android VN, iOS Global, iOS VN). Files patched here sync to your matching iOS Cloud Save region."
                  )}
                </p>
              </div>
            </div>
          </details>

          <details className="details-box">
            <summary>
              <span className="inline-icon-text">
                <IconChevronDown size={15} />
                <span>
                  {t(
                    "Phương án thay thế: Filza / TrollStore / Jailbreak",
                    "Alternative Method: Filza / TrollStore / Jailbreak"
                  )}
                </span>
              </span>
            </summary>
            <p className="small muted mt-xs">
              {t(
                "Mở Filza → Apps Manager → chọn Soul Knight / Kỵ Sĩ Nguyên Khí → chọn cả 2 thư mục Documents và Library (hoặc Documents + tệp .plist trong Library/Preferences/) → nén thành .zip → sửa trên trình duyệt này → đóng hẳn game rồi giải nén chép đè đúng các tệp .data / .data.new và tệp .plist vào vị trí cũ.",
                "Open Filza → Apps Manager → Soul Knight → select both Documents and Library → zip them → patch right here in Safari → force-close the game and replace the .data / .data.new files and .plist in place."
              )}
            </p>
          </details>

          <details className="details-box">
            <summary>
              <span className="inline-icon-text">
                <IconChevronDown size={15} />
                <span>
                  {t(
                    "Phương án thay thế: iMazing (.imazingapp) trên Windows / macOS",
                    "Alternative Method: iMazing (.imazingapp) on Windows / macOS"
                  )}
                </span>
              </span>
            </summary>
            <p className="small muted mt-xs">
              {t(
                "Mở iMazing trên PC → Manage Apps → Device → chọn Soul Knight → Back Up App Data để xuất tệp .imazingapp → nạp thẳng tệp .imazingapp lên trang web này (cấu trúc Container và Info.plist được giữ nguyên vẹn) → tải gói đã sửa về và nạp lại bằng Restore App Data.",
                "In iMazing on PC → Manage Apps → Device → Soul Knight → Back Up App Data to export .imazingapp → load it directly here (Container layout and Info.plist are preserved verbatim) → push back via Restore App Data."
              )}
            </p>
          </details>

          <details className="details-box">
            <summary>
              <span className="inline-icon-text">
                <IconChevronDown size={15} />
                <span>
                  {t(
                    "Mẹo: Cài trang web ra Màn hình chính iPhone để dùng Offline 100% (PWA)",
                    "Tip: Add this page to your iPhone Home Screen to use 100% Offline (PWA)"
                  )}
                </span>
              </span>
            </summary>
            <p className="small muted mt-xs">
              {t(
                "Mở trang này bằng Safari → bấm nút Chia sẻ (biểu tượng mũi tên hướng lên ở thanh dưới cùng) → kéo xuống chọn Thêm vào MH chính (Add to Home Screen) → bấm Thêm. Từ lần sau bạn có thể mở trực tiếp từ biểu tượng trên màn hình ngay cả khi không có mạng.",
                "Open this page in Safari → tap the Share button (square with upward arrow) → scroll down and tap Add to Home Screen → tap Add. Next time you can launch it offline straight from your Home Screen."
              )}
            </p>
          </details>
        </div>
      </section>

      {/* About, License & Community Credits */}
      {hideAboutOnDesktop ? (
        <div className="about-mobile-fallback">
          <AboutCreditsCard lang={lang} />
        </div>
      ) : (
        <AboutCreditsCard lang={lang} />
      )}
    </div>
  );
};
