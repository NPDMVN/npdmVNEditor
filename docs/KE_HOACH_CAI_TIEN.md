# Kế hoạch cải tiến npdmVNEditor

**Đề xuất ngày 17/12/2026** · Mốc đối chiếu [v1.3.2](../app/build.gradle.kts#L18) (`684eaf2`, versionCode 12) · Soul Knight 8.8.1

**Ưu tiên bản đầu tiên cho Hoàn tác.** Sau khi đổi tài khoản, người dùng cần biết chính xác phiên nào sẽ được khôi phục. Nếu thiếu bản gốc, ứng dụng phải dừng trước khi thay đổi dữ liệu và chỉ rõ cách xử lý.

## Lộ trình đề xuất

| Mốc | Kết quả người dùng nhận được | Công sức ước tính |
|---|---|---:|
| **v1.3.3** | Hoàn tác theo tài khoản, phát hiện thiếu bản gốc, dừng khi sao lưu bắt buộc thất bại | 4–6 ngày |
| **v1.4.0** | Xem trước thay đổi, khôi phục được sau khi thao tác nhiều tệp bị gián đoạn | 10–15 ngày |
| **v1.5.0** | Dễ chọn bản sao lưu, kiểm tra tương thích và mở lại ứng dụng nhanh hơn | 6–9 ngày |

Tổng dự kiến **20–30 ngày công** cho một lập trình viên Android/Kotlin có thể làm việc với Rust, gồm viết kiểm thử và chạy thử trên LDPlayer cùng một máy Android đã Root. Ước tính giả định có sẵn thiết bị và dữ liệu thử. Đánh giá lại sau v1.3.3, nhất là thời gian kiểm tra các định dạng save. Chưa ấn định ngày phát hành.

## 1. v1.3.3 · Ngăn hoàn tác nhầm và báo thành công sai

**Đã triển khai các mục 1.1–1.4 trong APK cục bộ** (`versionCode 13`). Bản này giữ chứng thư ký của v1.3.2 và có đủ bốn ABI. SHA-256 của APK là `26d862c4a567226ac9e01cc6ce1d80dc5f8ae71f285ef3270ca3fdd3d57a66ef`.

- 32 kiểm thử JVM và 9 kiểm thử Rust đạt. [15 ca kiểm thử cho Sửa nhanh và Hoàn tác](../core/shell/src/test/kotlin/com/dmedit/core/shell/QuickRollbackStoreTest.kt) bao gồm đổi tài khoản, thiếu tệp, sai mã băm, thay đổi sau sao lưu, thiếu dung lượng và mất quyền đọc lại sau khi ghi.
- Cài đè từ v1.3.2 trên máy ảo Android 14 x86_64 với hai UID giả. Gói `.skdb` và bản gốc được chuyển sang thư mục mới đều giữ nguyên nội dung. Lịch sử cảnh báo khi bản gốc bị thiếu hoặc bị sửa. Đã kiểm tra tiếng Việt, tiếng Anh, giao diện sáng và tối, màn hình dọc và ngang.
- **Còn cần thử trên thiết bị có Root cho ứng dụng.** Máy ảo thử nghiệm không cấp Root cho npdmVNEditor. Chưa xác minh thao tác ghi và hoàn tác với game thực tế trên LDPlayer hoặc điện thoại ARM64.

| Việc cần làm theo thứ tự | Căn cứ từ v1.3.2 | Tiêu chí nghiệm thu |
|---|---|---|
| **1.1. Lọc phiên theo gói game và UID** | [Nút Hoàn tác](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/QuickModViewModel.kt#L407) lấy phiên đầu của lịch sử chung. | Sửa A rồi chuyển sang B. Nếu B chưa có phiên, nút bị vô hiệu hóa. Nếu có, chỉ hiện phiên của B. Lịch sử vẫn cho xem A và yêu cầu chuyển đúng tài khoản trước khi khôi phục. Tài khoản khách được tách riêng. |
| **1.2. Giữ bản gốc cùng lịch sử** | [Bản gốc](../core/shell/src/main/kotlin/com/dmedit/core/shell/AndroidRootBackend.kt#L53) nằm trong bộ nhớ đệm, [lịch sử](../core/shell/src/main/kotlin/com/dmedit/core/shell/AppStoragePaths.kt#L39) nằm trong vùng lưu trữ lâu dài. [Hoàn tác](../core/shell/src/main/kotlin/com/dmedit/core/shell/SoulKnightQuickPatchEngine.kt#L1336) có thể bỏ qua tệp thiếu rồi [xóa phiên](../core/shell/src/main/kotlin/com/dmedit/core/shell/SoulKnightQuickPatchEngine.kt#L1425). | Lưu theo mã phiên riêng, giữ giới hạn 10 phiên hiện có. Khi nâng cấp, chuyển các bản gốc còn đọc được và đánh dấu phiên thiếu. Kiểm tra đủ tệp trước khi ghi. Thiếu 1 trong 3 tệp thì ghi 0 tệp, giữ phiên và gợi ý tìm bản `.skdb`. |
| **1.3. Tôn trọng lựa chọn sao lưu** | [Sao lưu tự động](../core/shell/src/main/kotlin/com/dmedit/core/shell/SoulKnightQuickPatchEngine.kt#L1444) có thể bỏ qua tệp đọc lỗi. [Áp dụng](../core/shell/src/main/kotlin/com/dmedit/core/shell/SoulKnightQuickPatchEngine.kt#L502) vẫn tiếp tục khi tạo gói thất bại. | Khi bật sao lưu, đối chiếu danh sách tệp cần bảo vệ với gói vừa tạo và kiểm tra mã băm. Nếu thiếu tệp hoặc hết dung lượng, dừng trước lần ghi đầu tiên, cho phép thử lại. Khi tắt tạo `.skdb`, vẫn cần bản gốc để hoàn tác Sửa nhanh. |
| **1.4. Báo đúng kết quả** | Sửa nhanh có thể [bỏ qua tệp thiếu](../core/shell/src/main/kotlin/com/dmedit/core/shell/SoulKnightQuickPatchEngine.kt#L524) rồi [báo hoàn tất](../core/shell/src/main/kotlin/com/dmedit/core/shell/SoulKnightQuickPatchEngine.kt#L1325). | Nếu chỉ chọn thay đổi cần `game.data` nhưng tệp này thiếu, báo rõ chưa áp dụng mục nào. Nếu chỉ thực hiện được một phần, liệt kê mục bị bỏ qua và lý do bằng ngôn ngữ đã chọn. |

**Việc đầu tiên** là viết kiểm thử với hai UID giả lập và một phiên thiếu tệp. Cho kiểm thử tái hiện hành vi hiện tại trước khi sửa. Kiểm tra thêm trường hợp đã chơi tiếp sau lần sửa hoặc đã đổi tài khoản từ lúc mở hộp thoại. Nếu dữ liệu đích đã thay đổi, dừng và yêu cầu xem lại.

## 2. v1.4.0 · Xem trước và phục hồi khi bị gián đoạn

**Đã triển khai trong APK cục bộ v1.4.0** (`versionCode 14`). Bản cập nhật giao diện giữ chứng thư ký, mã phiên bản và đủ bốn ABI. SHA-256 mới là `a77e7f72b3dac0c553f91811eedf49a45ce691a081b64532752df89987ac0c4a`. Bản v1.4.0 trước khi đổi giao diện có SHA-256 `d5cd614a5f770c2913c3c4fcb0eca93f2c803382c321b0e75ff6685bcf451b49`.

[Sửa nhanh](../core/shell/src/main/kotlin/com/dmedit/core/shell/SoulKnightQuickPatchEngine.kt#L493) tạo bản xem trước bằng [SaveDraft](../core/shell/src/main/kotlin/com/dmedit/core/shell/SaveDraft.kt). [SaveCoordinator](../core/shell/src/main/kotlin/com/dmedit/core/shell/SaveCoordinator.kt) kiểm tra gói game, UID và phạm vi khóa XML. [SaveJournal](../core/shell/src/main/kotlin/com/dmedit/core/shell/SaveJournal.kt) quản lý bản gốc và phiên gián đoạn. Các luồng ghi dưới đây dùng chung quy trình này.

1. **Lập danh sách thay đổi.** Bắt đầu với Sửa nhanh. Từ lựa chọn hiện tại, xác định UID, tệp sửa, tệp tạo mới, mục bỏ qua và lý do. Dùng cùng danh sách để xem trước và thực thi. Hiển thị tóm tắt ngay trên màn hình, cho mở chi tiết giá trị cũ và mới. Khi không có thay đổi thực tế, ghi 0 tệp và không tạo phiên thừa.
2. **Kiểm tra ngay trước khi ghi.** Mỗi gói game chỉ được có một thao tác ghi tại một thời điểm. Kiểm tra lại quyền Root, trạng thái game, UID, định dạng và mã băm của tệp. Khi có UID đăng nhập, bảo vệ các tệp dữ liệu mặc định không thuộc UID. Phân biệt tệp dùng chung theo định dạng với tệp riêng từng tài khoản. Nếu chưa xác định được đích, dừng để quét lại.
3. **Lưu trạng thái phục hồi trước lần ghi đầu tiên.** Ghi danh sách tệp, mã băm và bản gốc vào thư mục riêng của ứng dụng. Mỗi đường dẫn chỉ giữ bản gốc đầu tiên, kể cả khi XML được cập nhật hai lần. Đánh dấu tệp do phiên tạo mới. Ghi nhật ký qua tệp tạm rồi thay thế để tránh lịch sử bị ghi dở.
4. **Ghi và kiểm chứng.** Giữ phép kiểm tra giải mã sau mã hóa và đọc lại byte trên đĩa. Mọi lần thay đổi `game.data` phải đồng bộ qua `SoulKnightFormatSyncer.syncGameDataToPlayerPrefs(...)` cho đúng UID. Chỉ báo hoàn tất sau khi tất cả bước bắt buộc đều đạt.
5. **Phục hồi khi lỗi.** Nếu ghi dở, trả lại bản gốc theo thứ tự ngược và xử lý tệp mới của phiên. Nếu ứng dụng bị đóng, kiểm tra nhật ký lúc mở lại. Khi dữ liệu đã bị thay đổi từ bên ngoài hoặc mất quyền Root, giữ phiên chờ xử lý và chặn ghi tiếp vào cùng đích. Hiển thị rõ tệp nào còn cần phục hồi.

**Thứ tự tích hợp** là Sửa nhanh và Hoàn tác, sau đó đến Sửa thủ công, Khôi phục, Sửa lỗi save và Chuyển UID. Với dữ liệu dùng chung như `playerprefs.xml`, kiểm tra cả các khóa của UID khác. Tránh ghi đè tiến trình mới của B khi phục hồi A.

**Điều kiện nghiệm thu** là thử ngắt sau từng bước ghi, bao gồm ngay sau khi ghi `game.data` và trước khi đồng bộ XML. Mỗi lần thử phải khôi phục đúng dữ liệu ban đầu hoặc hiển thị phiên chờ phục hồi rõ ràng. Chỉ báo thành công khi đã ghi đủ. Bấm hai lần liên tiếp chỉ tạo một phiên.

### Kết quả kiểm tra v1.4.0

- Đạt 45/45 kiểm thử JVM và 9/9 kiểm thử Rust. [13 ca mới](../core/shell/src/test/kotlin/com/dmedit/core/shell/SaveJournalTest.kt) dùng tệp và dữ liệu giả, thử ngắt sau từng bước ghi `game.data`, XML và tệp mới, ngắt khi phục hồi, mất quyền, thay đổi bên ngoài và xác nhận đồng thời.
- Đã cài đè APK release từ v1.3.3 trên máy ảo Android 14 x86_64. Mã băm lịch sử và gói `.skdb` thử nghiệm không đổi. Khi ứng dụng thiếu Root, phiên chờ giả lập vẫn hiển thị gói, UID và tên tệp sau khi thử phục hồi. Ứng dụng tự xóa nhật ký của phiên chưa ghi tệp nào và chuyển thông báo thiếu Root giữa tiếng Việt và tiếng Anh ngay khi đổi ngôn ngữ.
- Đã chạy riêng hộp thoại xem trước với dữ liệu giả trong bản kiểm thử. Màn hình hiển thị đúng số tệp sửa và tạo mới, giữ chi tiết `10 → 30` khi xoay ngang và ẩn nút Áp dụng khi không có thay đổi.
- Đã cài đè giao diện mới lên v1.4.0 trên máy ảo Android 14. Đã xem bố cục sáng, tối và ngang, kiểm tra nhãn ở chiều rộng 320 dp với cỡ chữ 130%, đổi ngôn ngữ và đối chiếu số mục đã chọn khi điều chỉnh cấu hình.
- Chưa kiểm tra ghi vào save thật trên thiết bị ARM64 đã Root hoặc LDPlayer. Các mục nghiệm thu trên thiết bị bên dưới vẫn cần kiểm tra trước khi phát hành công khai.

## 3. v1.5.0 · Dễ tìm bản sao lưu và kiểm tra tương thích

| Ưu tiên | Thay đổi | Cách đo |
|---|---|---|
| Cao | [Danh sách sao lưu](../feature/backups/src/main/kotlin/com/dmedit/feature/backups/BackupsViewModel.kt#L78) đang bỏ qua gói đọc lỗi. Hiện cả gói lỗi, cho lọc theo ngày, UID nếu xác định được và nguồn tạo. Phân biệt gói cũ, gói chưa kiểm tra, gói đã kiểm tra và gói lỗi. | Thử với gói v2 đúng, v2 sai mã băm, gói cũ và gói hỏng. Hiện đủ bốn gói, chặn khôi phục gói lỗi và chỉ báo đã xác minh SHA-256 khi thực sự đối chiếu được. |
| Cao | Tách bản phục hồi cá nhân khỏi bản xuất chia sẻ. [Bản tự động](../core/shell/src/main/kotlin/com/dmedit/core/shell/SoulKnightQuickPatchEngine.kt#L1482) có thể giữ thông tin tài khoản. Khi xuất, mặc định tạo bản sao đã lọc, che UID trong tên tệp và nêu rõ dữ liệu còn lại. | Dùng UID giả để kiểm tra tên gói, tên tệp bên trong, thông tin mô tả và XML. Nếu chưa lọc hết, cảnh báo trước khi xuất. Bản gốc giữ nguyên mã băm. |
| Cao | Lấy phiên bản ứng dụng từ bản cài đặt, phiên bản hỗ trợ từ hồ sơ game. Kiểm tra cấu trúc và cho xem phần thêm, sửa, xung đột trước khi [gộp bộ thiết lập JSON](../core/shell/src/main/kotlin/com/dmedit/core/shell/ProfileRepository.kt#L157). Cho quay lại bộ gần nhất. | Gói sai kiểu dữ liệu không thay đổi cấu hình. Phiên bản game chưa kiểm chứng được ghi nhãn rõ. Giữ nguyên trường lạ trong save và không tự áp dụng quy tắc sửa của bản cũ lên dữ liệu chưa nhận diện. |
| Sau khi đo | [Khi quay lại ứng dụng](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/QuickModViewModel.kt#L143) có thể quét hai lần khi chọn UID thủ công. Tách kiểm tra tài khoản khỏi tải lại danh mục. Chỉ dùng lại dữ liệu tĩnh còn hợp lệ. | Đo 20 lần trên mỗi thiết bị với cùng bộ save. Mục tiêu giảm ít nhất 25% thời gian trung vị từ lúc quay lại đến khi thao tác được, vẫn phát hiện đủ 20/20 lần đổi UID trong bài thử riêng. |

## Kiểm thử và phát hành

**Kết quả đã xác nhận trên mã v1.3.2** gồm 17/17 kiểm thử JVM và 9/9 kiểm thử Rust đạt trên Windows với Rust GNU. Các rủi ro nêu trên được nhận diện qua đọc mã. Chưa chạy thử trên Android hoặc LDPlayer. Chỉ dùng dữ liệu giả hoặc bản sao dành riêng cho kiểm thử.

Trước mỗi bản phát hành, chạy lại hai bộ kiểm thử hiện có cùng các ca mới của mốc đó, rồi kiểm tra các tình huống sau.

- [ ] **Tài khoản và định dạng.** Khách, một UID, hai UID, UID chọn thủ công, tệp mặc định tồn tại song song, các đuôi `.data`, `.data.new`, `.data.rij`. So sánh dữ liệu ngoài phạm vi đã chọn trước và sau thao tác.
- [ ] **Khả năng phục hồi.** Thiếu dung lượng, mất Root, XML lỗi, xóa bộ nhớ đệm, hai thao tác trong cùng giây, lưu phiên thứ 11 và mở lại ứng dụng. Kiểm tra cả trường hợp tệp mới được tạo.
- [ ] **Trải nghiệm.** Điện thoại ARM64 và LDPlayer x86_64, dọc và ngang, sáng và tối, tiếng Việt và tiếng Anh. Thử đổi hướng khi xem trước, kiểm tra nút xác nhận và thông báo lỗi.
- [ ] **Cài đè.** Từ v1.3.2 với lịch sử và gói `.skdb` có sẵn, giữ `applicationId` và chứng thư ký, tăng `versionCode`. Đọc được bản cũ, khôi phục được phiên còn đủ dữ liệu. Xác nhận APK chứa đủ bốn ABI, kiểm tra R8/JNI và ghi SHA-256 của APK.

**Hoãn phát hành** nếu còn trường hợp ghi nhầm UID, làm mất bản gốc, báo thành công khi chưa ghi đủ hoặc nâng cấp làm mất dữ liệu. Giữ ứng dụng hoạt động ngoại tuyến. Để việc bổ sung game và thiết kế lại toàn bộ giao diện cho lần đánh giá sau.
