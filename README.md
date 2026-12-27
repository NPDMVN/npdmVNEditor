# npdmVNEditor

**Tải bản Android v1.5.2** · [GitHub APK](https://github.com/NPDMVN/npdmVNEditor/releases/download/v1.5.2/npdmVNEditor.apk) · [Google Drive](https://drive.google.com/file/d/1t15XQi3AG0gFZEQVDT3ZcBuDTwb7levG/view?usp=sharing) · [MediaFire](https://www.mediafire.com/file/xpx6dted4bleinb/npdmVNEditor_v1.5.2.apk/file)
**Mở bản iOS (Web trên Safari — Không cần Jailbreak)** · [Mở npdmVNEditor Web](https://npdmvn.github.io/npdmVNEditor/)

Chỉnh sửa và sao lưu dữ liệu **chỉ dành cho Soul Knight 8.9.0** (`80900`) trên **Android / LDPlayer** và **iOS (Safari)**. Hỗ trợ cả **Kỵ Sĩ Nguyên Khí (VN)** và **Soul Knight Quốc tế**.

- **Phiên bản Android hiện tại:** `v1.5.2` (chỉ hỗ trợ **Soul Knight 8.9.0** · [Xem ghi chú bản v1.5.2](docs/releases/v1.5.2.md))
- **Phiên bản iOS (Web/PWA Offline):** Chạy trực tiếp ngay trong trình duyệt Safari trên iPhone/iPad hoặc máy tính, xử lý 100% trên máy không tải tệp lên mạng ([Mở ngay](https://npdmvn.github.io/npdmVNEditor/))
- **Hướng dẫn** · [Xem video Android trên YouTube](https://youtu.be/25j17tUBn-I) • [Nhật ký bản v1.5.2](docs/releases/v1.5.2.md)
- **Tác giả** · Nguyễn Phan Đức Mạnh © 2026 • [YouTube @2ndofSeptember](https://www.youtube.com/@2ndofSeptember)
- **Ghi công người bạn siêu tốt bụng đã giúp triển khai cho nền tảng iOS** · `@PhoebaChupi (GOAT)`

---

## 1. Ứng dụng này làm được gì?

### Sửa nhanh theo cách bạn muốn

- Mặc định chỉ hiện UID đang dùng. Trên Android nhấn **Hiện UID cũ** cạnh **Quét lại** để xem các UID khác trên máy; trên iOS tự nhận diện đúng UID từ gói tệp save.
- Chạm một lần để đổi **giao diện sáng/tối** và ngôn ngữ **Tiếng Việt / English**.
- Chọn **No-IAP**, **Chuẩn Cloud** hoặc **Full Offline / Tối đa an toàn** rồi tùy chỉnh nhân vật, kỹ năng, trang phục và vật phẩm.
- Tự **nhận diện phiên bản game đang cài** (chỉ áp dụng cho **Soul Knight 8.9.0**; chỉ cho đọc và sao lưu khi khác phiên bản hoặc không xác định được phiên bản).
- **Chuẩn Cloud** và **No-IAP** tự động **bỏ qua 6 mục Thời Trang Rực Rỡ bị máy chủ xác thực trực tuyến** để giữ save sạch và an toàn nhất (vẫn giữ công tắc tự bật/tắt khi cần).
- Cập nhật **1.083 vũ khí** cùng lúc trong **Bàn Rèn và Sổ tay**, kèm 151 vật liệu, 294 bản vẽ, 190 tiến hóa/skin vũ khí, 59 thú cưng và 11 hiệu ứng tiêu diệt.
- Bản **iOS Web** tự đồng bộ cả 8 tệp dữ liệu trong `Documents/` và tệp `.plist` trong `Library/Preferences/`, giữ nguyên cấu trúc `.zip` / `.imazingapp`, có **Tab Nâng cao** (chỉnh sửa JSON & Plist) và **Xuất bản chia sẻ ẩn danh** (tự xóa thông tin đăng nhập).

### Sao lưu và hoàn tác

- Mở **Xem trước** để so sánh dữ liệu cũ và mới của từng tệp trước khi áp dụng.
- Trên Android: tìm **bản sao lưu** theo tên, UID, nguồn hoặc ngày; hỗ trợ **kiểm tra SHA-256**, **xuất bản chia sẻ đã lọc** và lịch sử **Hoàn tác** tối đa 10 lần gần nhất.
- Trên iOS Web: luôn giữ nguyên tệp gốc bạn chọn và xuất ra tệp `.zip` / `.imazingapp` mới đã chỉnh sửa để bạn chủ động kiểm tra trước khi chép đè.

---

## 2. Yêu cầu và cách dùng (3 bước)

### Dành cho Android / LDPlayer

Cần **Android 7.0 trở lên có quyền Root** hoặc giả lập **LDPlayer đã bật Root**.

1. **Cài đặt** tệp `npdmVNEditor.apk`. Cài đè bản cũ để giữ lịch sử hoàn tác.
2. **Đăng nhập** vào game rồi thoát hẳn. Mở npdmVNEditor, cấp quyền Root và chọn đúng bản game.
3. Trong **Sửa nhanh**, kiểm tra UID, bật **Sao lưu .skdb** và chọn cấu hình. Mở **Xem trước** rồi nhấn **Áp dụng**.

### Dành cho iOS (Không cần Jailbreak)

Đã kiểm chứng thực tế với Soul Knight 8.9.0 trên iOS bằng **SideStore + LiveContainer** (cũng hỗ trợ gói tệp từ Filza / TrollStore hoặc `.imazingapp` của iMazing).

1. **Nén & lưu bản gốc:** Đăng nhập vào game, vào hẳn sảnh chính rồi vuốt tắt hẳn game. Trong ứng dụng **Tệp (Files)** (`On My iPhone → LiveContainer → Data → Application → [Thư mục Soul Knight]`), chọn đúng 2 thư mục `Documents` và `Library` rồi nén thành `.zip` và đổi tên thành `Backup.zip` để giữ bản dự phòng.
2. **Chỉnh sửa ngay trên Safari:** Mở [npdmVNEditor Web](https://npdmvn.github.io/npdmVNEditor/) → nạp tệp `Backup.zip` (hoặc `.imazingapp` / tệp rời) → kiểm tra phiên bản `8.9.0` & đúng UID → chọn gói **Chuẩn Cloud** → bấm **Xem trước** → bấm **Áp dụng & Tải gói đã sửa**.
3. **Thay thế & tải lên iOS Cloud Save:** Tắt hẳn game, xóa 2 thư mục `Documents` và `Library` cũ (giữ nguyên `Backup.zip`, `LCContainerInfo.plist`, `SystemData`, `tmp`), giải nén tệp vừa tải trong `Downloads` rồi **Di chuyển (`Move`)** 2 thư mục `Documents` và `Library` mới vào lại thư mục Soul Knight → mở game bấm **Tải lên Cloud Save** ngay tại màn hình chính.

---

## 3. Lưu ý và bản quyền

Giữ riêng bản sao lưu cá nhân vì tên tệp và nội dung có thể chứa thông tin tài khoản. Khi cần chia sẻ cho người khác, hãy dùng chức năng **Xuất bản chia sẻ ẩn danh / đã lọc** và chỉ gửi cho người bạn tin cậy. Ứng dụng hoàn toàn miễn phí, chạy offline 100%, không mã độc và không thu thập dữ liệu. Dữ liệu có thể thay đổi khi game đồng bộ với máy chủ; tác giả không chịu trách nhiệm nếu tài khoản bị xử lý hoặc dùng bản chỉnh sửa từ bên thứ ba.

Dự án độc lập với ChillyRoom • [PolyForm Noncommercial 1.0.0](LICENSE) • [Ghi công tác giả](NOTICE)

<details>
<summary>Thông tin kỹ thuật và hướng dẫn biên dịch</summary>

[Mã phiên bản và SHA-256 của APK (v1.5.2)](docs/releases/v1.5.2.md) • [Biên dịch và kiểm thử trên Windows](docs/BUILD.md)

</details>
