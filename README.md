# npdmVNEditor

**Tải npdmVNEditor v1.4.2** · [GitHub APK](https://github.com/NPDMVN/npdmVNEditor/releases/download/v1.4.2/npdmVNEditor.apk) · [Google Drive](https://drive.google.com/file/d/1ZyfVg57xV0o-yJq1KjWhfOBYue1NF2CS/view?usp=sharing) · [MediaFire](https://www.mediafire.com/file/bvpp3m1eu58daim/npdmVNEditor_v1.4.2.apk/file)

Ứng dụng hỗ trợ **chỉnh sửa và sao lưu dữ liệu Soul Knight** trên thiết bị Android đã Root hoặc giả lập **LDPlayer**. Giao diện có chế độ sáng và tối, hỗ trợ tiếng Việt và tiếng Anh. Khi màn hình đủ rộng, bảng cấu hình và các tùy chọn hiển thị cạnh nhau.

- **Tác giả:** Nguyễn Phan Đức Mạnh (`© 2026`)
- **Kênh YouTube:** [youtube.com/@2ndofSeptember](https://www.youtube.com/@2ndofSeptember)
- **Video hướng dẫn chi tiết từ A–Z:** [Xem ngay trên YouTube](https://youtu.be/25j17tUBn-I)
- [Ghi chú bản 1.4.2 và SHA-256](docs/releases/v1.4.2.md) · [Các bản đã công bố trên GitHub](https://github.com/NPDMVN/npdmVNEditor/releases/latest)
- **Giấy phép:** [PolyForm Noncommercial 1.0.0](LICENSE) *(Miễn phí sử dụng & chỉnh sửa phi thương mại — bắt buộc giữ tên tác giả, xem [NOTICE](NOTICE))*

> `Required Notice: Copyright (c) 2026 Nguyễn Phan Đức Mạnh (https://github.com/NPDMVN/npdmVNEditor | https://www.youtube.com/@2ndofSeptember)`

---

## npdmVNEditor v1.4.2 cho Soul Knight 8.8.1

Trước khi cài, đối chiếu phiên bản và mã SHA-256 trong [ghi chú phát hành](docs/releases/v1.4.2.md). Hãy sao lưu tiến trình trước khi chỉnh sửa và giữ ứng dụng cũ khi cài đè để bảo toàn lịch sử hoàn tác.

- **Sửa tự động** đối chiếu lại Đá quý trong XML kể cả khi dữ liệu chính đã đúng. Chỉ nhân vật vượt cấp 7 được hạ về cấp 7.
- **Full Offline** đặt lại các ô số, kể cả ô vừa xóa. Cả ba cấu hình đều để Cá khô ở trạng thái giữ nguyên.
- **Sao lưu** cho phép tìm theo UID, ngày, nguồn hoặc tên tệp. Khi xuất bản lọc, ứng dụng đổi tên gói và bỏ XML. Tệp bên trong vẫn có thể chứa UID.
- **Tệp** vẫn hiển thị thư mục và `game.data` khi lọc theo UID. Các thay đổi tên và xóa tệp làm mới danh sách.

Editor nhận diện **Quốc tế** (`com.ChillyRoom.DungeonShooter`, 8.8.1 mã 80810), **CH Play VN** (`com.ChillyRoom.DungeonShooter.vn`, 8.8.1 mã 80812) và vẫn giữ gói `com.chillyroom.dungeonshooter.kt`.

Mở từng bản game để tạo dữ liệu lưu. Khi có nhiều bản trên cùng thiết bị, nhấn tên bản bên cạnh **Soul Knight** trong **Sửa nhanh** hoặc chọn bản trong **Tệp**. Editor ghi nhớ lựa chọn. Nếu chưa chọn, bản quốc tế được ưu tiên khi có mặt. Đổi bản sẽ quét lại UID và bỏ các mục đã chọn. Hãy kiểm tra tên gói, UID và danh sách tệp trong **Xem trước** trước khi ghi. Muốn khôi phục tệp `.skdb`, hãy chọn đúng bản game đã tạo bản sao lưu.

<details>
<summary>Nhật ký kỹ thuật v1.3.3 đến v1.4.1</summary>

[Ghi chú và kiểm thử v1.4.1](docs/releases/v1.4.1.md)

## Thay đổi trong mã nguồn v1.4.0

Bản [tối ưu độ mượt](docs/KE_HOACH_TOI_UU_DO_MUOT.md) chỉ nhận diện hai gói Soul Knight. Nếu máy cài cả hai, chọn gói trong **Tệp**. Sau khi quét thành công, nhấn chip UID để lọc tệp của tài khoản đang chọn. Khi quay lại từ game, ứng dụng kiểm tra lại thứ tự tệp và dấu thời gian. Khi xác nhận ghi, ứng dụng đọc lại thông tin tài khoản và đối chiếu dữ liệu gốc.

Các tab giữ vị trí cuộn. Danh sách vật phẩm hiện theo vùng đang xem, không cần bấm tải thêm. Trong bản xem trước, mỗi trang hiển thị tối đa 200 thay đổi của một tệp. Tính năng nhập JSON mới, quét save và khôi phục preset mặc định nằm trong **Cài đặt**.

**Giao diện Sửa nhanh** hiển thị trạng thái Root hoặc UID trên thẻ Soul Knight. Nhấn biểu tượng thông tin để kiểm tra kết nối hoặc xem danh sách tệp đã quét. Chọn cấu hình, mở từng nhóm tùy chỉnh và kiểm tra số mục đang chọn. Công tắc sao lưu `.skdb` và nút Xem trước luôn nằm phía dưới.

Trong **Sửa nhanh**, chọn **Xem trước** để kiểm tra gói game, UID, định dạng, tệp sẽ sửa hoặc tạo và lý do bỏ qua từng mục. Chạm vào tên tệp để so sánh giá trị cũ và mới. Ký hiệu `∅` chỉ trường chưa tồn tại hoặc đã bị xóa. Khi không có thay đổi, ứng dụng không ghi tệp và không tạo phiên hoàn tác.

- **Áp dụng** dùng đúng dữ liệu đã xem. Ứng dụng kiểm tra lại Root, tiến trình game, UID, định dạng và dữ liệu gốc. Nếu dữ liệu đã đổi, hãy quét lại và xem trước lần nữa.
- **Phục hồi khi bị gián đoạn** dùng bản gốc lưu trong thư mục riêng của ứng dụng. Khi một bước ghi thất bại, ứng dụng trả lại các tệp theo thứ tự ngược và xóa tệp mới do phiên tạo. Khi mở lại, ứng dụng kiểm tra các phiên ghi dở.
- **Phiên chờ phục hồi** xuất hiện trong Sửa nhanh khi không thể xác minh hoặc trả lại bản gốc. Ứng dụng chặn ghi vào cùng gói game. Đóng game, kiểm tra quyền Root và UID rồi chọn **Thử phục hồi lại**. Nếu tệp đã thay đổi từ bên ngoài, hãy giữ lại dữ liệu ứng dụng và sao lưu tiến trình hiện tại để đối chiếu. Không xóa dữ liệu ứng dụng khi còn phiên chờ.
- **Khôi phục từ .skdb** chỉ ghép khóa chơi game của UID đích vào XML dùng chung khi đã đăng nhập. Để chuyển từ tài khoản khác, dùng chức năng Chuyển UID.

Quy trình này áp dụng cho Sửa nhanh, Hoàn tác, lưu trực tiếp trong trình sửa thủ công, chuyển định dạng, khôi phục gói, sửa lỗi save và chuyển UID. Chỉnh sửa tệp bên trong một gói sao lưu vẫn diễn ra trên chính gói đó.

## Thay đổi trong mã nguồn v1.3.3

- **Hoàn tác theo tài khoản.** Nút Hoàn tác chọn phiên gần nhất của đúng gói game và UID đang dùng. Kiểm tra UID, ngày giờ và số tệp rồi xác nhận. Có thể xem lịch sử của tài khoản khác và chuyển về đúng tài khoản để khôi phục.
- **Giữ tối đa 10 phiên trên máy.** Khi mở Sửa nhanh sau khi nâng cấp, ứng dụng chuyển các bản gốc còn đọc được từ bộ nhớ đệm sang thư mục riêng. Phiên thiếu bản gốc hoặc có tệp sai mã băm vẫn xuất hiện trong lịch sử kèm cảnh báo. Hãy tìm bản `.skdb` trong mục Sao lưu để khôi phục. Không xóa bộ nhớ đệm trước lần mở đầu tiên sau khi nâng cấp.
- **Kiểm tra trước khi ghi.** Nếu bật sao lưu tự động, Sửa nhanh kiểm tra danh sách tệp và SHA-256 của gói `.skdb` trước khi ghi dữ liệu game. Nếu có lỗi, kiểm tra dung lượng trống và quyền đọc rồi thử lại. Khi tắt tùy chọn này, ứng dụng vẫn lưu bản gốc cho Hoàn tác. Trước lần ghi đầu tiên, ứng dụng kiểm tra lại các tệp cần sửa và ước tính dung lượng trống cần thiết.
- **Báo kết quả từng phần.** Nếu thiếu tệp, màn hình cho biết những lựa chọn nào bị bỏ qua. Nếu không thể xác nhận kết quả ghi, ứng dụng giữ bản gốc và báo tên tệp. Hãy xem nhật ký và kiểm tra lại dữ liệu trước khi thử lại.

Với phiên tạo từ v1.3.3, Hoàn tác đối chiếu mã băm của tệp hiện tại với nội dung ngay sau lần sửa. Phiên v1.3.2 chỉ có thời gian sửa để đối chiếu, nên hãy sao lưu tiến trình hiện tại trước khi dùng phiên cũ.

</details>

## 1. Ứng dụng này làm được gì?

### Sửa nhanh và xem trước
- **Nhân vật & Skin:** Mở khóa **42 nhân vật** (cấp tối đa Lv.7), đủ kỹ năng 1/2/3, **58 thú cưng**, Thẻ Hồi Sinh và 5 đồ Phòng khách Lv.5.
- **3 cấu hình nhanh**
  - **An toàn cho nick chính (No-IAP):** Chỉ mở những skin mua bằng Đá quý (Gems), tránh đụng vào vật phẩm nạp tiền thật.
  - **Chuẩn Cloud** mở trang phục và bổ sung nguyên liệu. Cá khô mặc định được giữ nguyên.
  - **Full Offline** chọn 26 tùy chọn. Mặc định là 500.000 Đá quý, 100.000 Xu mùa giải, 500.000 Tiền sắt, 500 nguyên liệu, 99 hạt giống và 99 phiếu.
- Sau khi **Quét lại**, mở **Tiền tệ** và đọc dòng **Cá khô trong kho**. Ứng dụng lấy giá trị từ `$.materials.material_fish` trong `item_data` của UID đã chọn. Kho hợp lệ thiếu mục này có giá trị 0. Nếu không đọc được kho, ứng dụng báo chưa đọc được. Ô nhập là số dự định ghi. Số trong kho có thể khác số dư do game hiển thị sau khi đăng nhập.
- **Chọn lẻ nhân vật:** Tự chọn riêng từng tướng bạn muốn mở (hỗ trợ tìm kiếm theo cả tên Tiếng Việt và Tiếng Anh).
- **Kho đồ & Vũ khí:** Nạp **145 nguyên liệu/mảnh/băng nhạc**, 47 hạt giống, **291 bản vẽ** đã nghiên cứu, 229 loại phiếu đổi quà, vé dùng thử, lông vũ Boss Rush, 6 ô vườn, xe máy, đòn tay không, **28 vũ khí Thần thoại Lv.3** chuẩn game và 15 trang sức.
- **Sổ tay & Các chế độ chơi:** Mở khóa **1.083 vũ khí** ở Bàn Rèn & Sổ tay Hầm, **182 vũ khí tiến hóa & skin vũ khí**, 20 Chip Lv.10, 25 Quái vật, 35 Ấn ký, 11 hiệu ứng kết liễu, toàn bộ chế độ/độ khó (Badass, Đấu Boss, Cội Nguồn, Ma Trận…) và trọn bộ **Đảo Điên 8.8.1** (**6 bản đồ, 4 trụ, 41 tướng, 2 NPC, 22 nâng cấp & mục chọn riêng 83 bản vẽ chế tạo Workshop**).

### Bảo vệ dữ liệu an toàn, dễ quay lại như cũ
- **Tự nhận diện đúng tài khoản:** Tự động khóa vào đúng tài khoản game bạn đang đăng nhập, hạn chế tối đa lỗi sửa nhầm.
- **Tự sao lưu và Hoàn tác.** Sửa nhanh lưu bản gốc trước khi ghi, giữ tối đa 10 phiên gần nhất trên máy và cho chọn thêm bản sao lưu `.skdb`.
- **Khám sức khỏe Save:** Kiểm tra và tự sửa lỗi dữ liệu trước khi bạn tải lên Cloud.
- **Chuyển Save sang tài khoản khác:** Hỗ trợ chép hoặc nạp lại bản sao lưu sang tài khoản mới sạch sẽ.
- **Dùng được lâu dài:** Chuyển đổi tức thì **Tiếng Việt ↔ Tiếng Anh**; khi Soul Knight ra bản cập nhật mới, app có sẵn tính năng tự quét đồ mới ngay trong Cài đặt.

---

## 2. Yêu cầu & Cách sử dụng (3 bước)

**Yêu cầu:** Máy Android đã **Root** (Android 7.0 trở lên) **hoặc** giả lập **LDPlayer** trên máy tính *(vào Cài đặt LDPlayer → Khác → bật Quyền Root)*.

1. **Tải và cài đặt:** Tải tệp `npdmVNEditor.apk` từ [mục Releases chính thức](https://github.com/NPDMVN/npdmVNEditor/releases/latest) và cài vào máy/giả lập.
2. **Đăng nhập game trước:** Mở **Soul Knight**, đăng nhập vào tài khoản của bạn rồi **thoát hẳn game**.
3. Mở **npdmVNEditor** → cấp quyền Root → chọn gói phù hợp (*No-IAP* hoặc *Full Offline*) → **Xem trước** → kiểm tra UID và các thay đổi → **Áp dụng**. Đợi xác nhận ghi thành công rồi mở game.

**Lưu ý nhỏ để an toàn hơn:**
- Chỉ chọn **Mở các chế độ chơi** sẽ giữ nguyên vật dụng phòng khách, vé và màn Quái vật. Muốn thay đổi những mục này, hãy chọn từng ô tương ứng.
- Vé dùng thử và lông vũ Boss Rush dùng số lượng của nhóm **Phiếu**. Nếu số lượng đang có cao hơn, ứng dụng giữ nguyên.
- Khi ô tiền tệ đang bật, hãy nhập một số hoặc bỏ chọn. Để trống sẽ khóa **Xem trước**. Nhập **0** nghĩa là đặt số dư về 0.
- Nên giữ nguyên **Cá khô (Fish Chips)** vì đây là tiền nạp thật. Khi bỏ chọn, ô tiền tệ và màn hình **Xem trước** đều ghi “Giữ nguyên”. Số lượng nguyên liệu không áp dụng cho Cá khô. Nếu lần lưu trước đã thay đổi số dư, hãy kiểm tra bản sao lưu trước khi dùng **Hoàn tác** vì thao tác này khôi phục cả phiên.
- Luôn dùng màn hình **Sửa Nhanh**, không tự ý sửa các tệp có cảnh báo đỏ ở mục **Tệp Save**.
- Nên bấm **Khám sức khỏe Save** trước khi tải dữ liệu lên Cloud của game.

---

## 3. Quyền truy cập, giới hạn và bản quyền

- Ứng dụng không khai báo quyền `INTERNET` và xử lý tệp trên thiết bị. Quyền Root cho phép thay đổi dữ liệu ứng dụng khác. Không gửi gói sao lưu hoặc ảnh có thông tin tài khoản cho người lạ.
- **Miễn trừ trách nhiệm:** Ứng dụng chỉ phục vụ nhu cầu trải nghiệm cá nhân và học tập. Việc chỉnh sửa dữ liệu game có thể vi phạm quy định của nhà phát hành. Tác giả **Nguyễn Phan Đức Mạnh** **không chịu bất kỳ trách nhiệm nào** nếu người dùng bị khóa/ban tài khoản, mất dữ liệu hoặc cài đặt các bản APK đã bị người khác chỉnh sửa/đóng gói lại (repack). Ứng dụng độc lập, không liên kết với ChillyRoom.
- **Quy định tái sử dụng (Giấy phép chuẩn quốc tế [PolyForm Noncommercial 1.0.0](LICENSE)):**
  - **Được phép:** Tải miễn phí, học tập, chỉnh sửa mã nguồn, thêm tính năng, tự build lại và chia sẻ phi thương mại.
  - **Bắt buộc:** Giữ nguyên ghi công tác giả gốc **Nguyễn Phan Đức Mạnh** cùng tệp [LICENSE](LICENSE) và [NOTICE](NOTICE).
  - **Nghiêm cấm:** Bán lại, thu phí tải/mở khóa, gắn quảng cáo kiếm tiền, dùng làm dịch vụ mod thuê hoặc chèn mã độc.

---

## 4. Dành cho lập trình viên (Mã nguồn & Hướng dẫn tự Build)

<details>
<summary>Bấm vào đây để xem kiến trúc mã nguồn, lệnh build và hướng dẫn mở rộng tính năng</summary>

### Kiến trúc dự án
```text
dmedit/
├── app/                      # Ứng dụng chính, MainActivity, icons, assets/profiles/*, proguard-rules.pro
├── core/
│   ├── model/                # Data models (@Serializable), GameProfile, VisualSchema, StorageModels
│   ├── native-bridge/        # Cầu nối JNI tới libdmedit_core.so (x86_64, x86, arm64-v8a, armeabi-v7a)
│   └── shell/                # Root backend, FormatSyncer, QuickPatchEngine, AdvancedTools, ProfileRepository, I18n
├── feature/
│   ├── editor/               # QuickModScreen (Sửa Nhanh), DualEditorScreen (Visual + Sora Raw Code)
│   ├── explorer/             # Trình duyệt tệp Root + cảnh báo file mặc định không UID
│   ├── backups/              # Quản lý sao lưu .skdb v2 (SHA-256 + sửa trực tiếp trong gói)
│   ├── spoofer/              # Xóa Account ID, đổi SSAID (Plain XML & ABX Binary), Soft Reboot
│   └── settings/             # Chẩn đoán Root, Ngôn ngữ VI/EN, Nạp Profile, Cập nhật Preset động
└── rust/
    └── crates/
        ├── dmedit-core/      # Codec (XOR/DES/AES-BOM), JSON AST lossless patcher, XML Sanitizer, ABX, SKDB v2
        ├── dmedit-jni/       # Export 24 hàm JNI -> libdmedit_core.so
        └── dmedit-root-helper/ # Binary native atomic-write / stat chạy trực tiếp dưới quyền root
```

### Yêu cầu môi trường build
- **JDK 17** và **Android SDK 34** (`compileSdk = 34`, `targetSdk = 34`, `minSdk = 24`).
- *(Chỉ cần khi sửa lõi Rust)* **Rust toolchain** + **Android NDK 26.x**. Nếu chỉ sửa giao diện Kotlin/Preset/Schema, bạn có thể dùng ngay các thư viện `.so` và `dmedit-helper-*` đã biên dịch sẵn trong repo.

### Lệnh biên dịch APK (Windows PowerShell)
```powershell
# Khi sửa mã Rust trên Windows, dùng toolchain đã cài đủ bốn Android target
.\rust\scripts\build-android-libs.ps1 -Toolchain stable-x86_64-pc-windows-gnullvm

# Biên dịch bản Release
.\gradlew.bat :app:assembleRelease --no-daemon --no-parallel --console=plain
```
APK đầu ra: `app/build/outputs/apk/release/npdmVNEditor-release.apk`.

### Chạy kiểm thử tự động (JVM & Rust)
```powershell
# Unit test Kotlin/JVM (XML sync, preset merge, mythic dedupe, backup sanitizer, JSONPath)
.\gradlew.bat testDebugUnitTest --no-daemon --no-parallel

# Unit test lõi Rust
Set-Location rust
cargo +stable-x86_64-pc-windows-gnullvm test --workspace --locked
```

### Hướng dẫn mở rộng & quy tắc kỹ thuật bắt buộc
1. Cấu hình Soul Knight nằm trong `app/src/main/assets/profiles/soul_knight/`. Nếu cần cập nhật gói trò chơi, hãy sửa cả `profile.json` và `<queries>` trong `AndroidManifest.xml`.
2. **Cập nhật vật phẩm/vũ khí khi game ra bản mới:** Sửa `app/src/main/assets/profiles/soul_knight/presets/full_resources_80810.json` hoặc dùng tính năng **Quét Save máy → Cập nhật Preset** ngay trong tab Cài đặt.
3. **Quy tắc an toàn khi chỉnh sửa code:**
   - Không ghi vào tệp shard mặc định không có `_UID_` khi phát hiện người dùng đã đăng nhập UID thật.
   - Mọi thay đổi `game.data` phải đồng bộ qua `SoulKnightFormatSyncer.syncGameDataToPlayerPrefs(...)`.
   - Luôn kiểm chứng `decrypt(encrypt(plain)) == plain` trước khi ghi xuống đĩa.
   - Khi thêm class `@Serializable` hoặc hàm JNI mới, kiểm tra quy tắc giữ class trong `app/proguard-rules.pro`.
   - Nếu phát hành bản chỉnh sửa độc lập để cài song song với bản gốc, hãy đổi `applicationId` trong `app/build.gradle.kts` và ký bằng keystore riêng.

</details>
