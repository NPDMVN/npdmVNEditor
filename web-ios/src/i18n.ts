import type { AppLang } from "./types";

export function bi(vi: string, en: string, lang: AppLang): string {
  return lang === "en" ? en : vi;
}

export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

export function editionTitle(edition: string, lang: AppLang): string {
  switch (edition) {
    case "global":
      return bi("Soul Knight iOS Quốc tế", "Soul Knight iOS Global", lang);
    case "vietnam":
      return bi(
        "Kỵ Sĩ Nguyên Khí iOS (App Store VN — Thử nghiệm)",
        "Soul Knight iOS Vietnam (App Store VN — Experimental)",
        lang
      );
    default:
      return bi("Chưa xác định bản iOS", "Unknown iOS Edition", lang);
  }
}

export function archiveKindLabel(kind: string, lang: AppLang): string {
  switch (kind) {
    case "imazingApp":
      return bi("Gói iMazing (.imazingapp)", "iMazing Package (.imazingapp)", lang);
    case "standardZip":
      return bi("Gói nén (.zip)", "ZIP Archive (.zip)", lang);
    default:
      return bi("Tệp rời (.data + .plist)", "Loose Files (.data + .plist)", lang);
  }
}

export interface WorkflowStepItem {
  step: number;
  titleVi: string;
  titleEn: string;
  descVi: string;
  descEn: string;
}

export const WORKFLOW_STEPS: WorkflowStepItem[] = [
  {
    step: 1,
    titleVi: "Nén save iOS",
    titleEn: "Zip iOS Save",
    descVi: "Chọn cả Documents + Library (.plist) thành .zip hoặc .imazingapp.",
    descEn: "Compress both Documents + Library (.plist) into .zip or .imazingapp.",
  },
  {
    step: 2,
    titleVi: "Nạp vào trình duyệt",
    titleEn: "Load in Browser",
    descVi: "Chạy offline 100% bằng Rust/WASM ngay trên thiết bị, không gửi file đi.",
    descEn: "Runs 100% offline via local Rust/WASM; files never leave your device.",
  },
  {
    step: 3,
    titleVi: "Sửa & Xác minh",
    titleEn: "Edit & Verify",
    descVi: "Chọn preset Chuẩn Cloud hoặc tùy chỉnh, xem trước & tải gói đã sửa.",
    descEn: "Pick Cloud-Safe or customize, preview changes & download edited archive.",
  },
  {
    step: 4,
    titleVi: "Thay thế & Cloud",
    titleEn: "Replace & Cloud",
    descVi: "Tắt hẳn game, xóa bản cũ (giữ Backup.zip), Move thư mục mới vào rồi lưu Cloud.",
    descEn: "Force-close game, delete old folders (keep Backup.zip), Move new ones in & upload Cloud.",
  },
];
