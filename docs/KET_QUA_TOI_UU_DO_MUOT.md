# Kết quả tối ưu npdmVNEditor

Ngày 18/12/2026 · [Kế hoạch và tiêu chí nghiệm thu](KE_HOACH_TOI_UU_DO_MUOT.md)

## Phạm vi đã triển khai

- Ứng dụng nhận diện hai gói Soul Knight qua Android PackageManager. Màn hình Tệp chỉ hiện bộ chọn khi cả hai cùng được cài đặt. Danh sách có bộ lọc theo UID. Cài đặt vẫn hỗ trợ nhập, quét và khôi phục preset.
- Phiên dùng chung giữ kết quả kiểm tra Root, gói, UID, thông tin tệp, XML và danh mục. Khi ứng dụng quay lại từ nền, bộ nhớ đệm chỉ được dùng lại khi thứ tự tệp và dấu nhận diện trùng nhau. Dấu nhận diện gồm đường dẫn, kích thước, inode, thời gian sửa nội dung và thời gian thay đổi metadata. Nếu thiếu dấu, ứng dụng quét lại.
- Khi ghi và phục hồi, ứng dụng đọc lại XML và thứ tự tệp, đối chiếu UID và dữ liệu gốc. Cache SHA-256 của lịch sử chỉ phục vụ giao diện. Việc đồng bộ XML, mã hóa, giải mã để đối chiếu, ghi nguyên tử, kiểm tra byte sau ghi và nhật ký phục hồi vẫn được giữ.
- Mỗi tệp có bản nháp độc lập. Các tác vụ giải mã, vá, xác thực và so sánh có thể chạy song song. Ứng dụng ghép kết quả theo thứ tự cố định rồi cập nhật các cờ XML. Bản xem trước phân trang mỗi 200 thay đổi. Chỉ khi người dùng xác nhận, ứng dụng mới bắt đầu ghi lần lượt.
- Năm tab giữ trạng thái cuộn. Sửa nhanh, các nhóm lồng nhau và danh sách dài trong trình sửa dùng LazyColumn. Nhập số và Raw được gom theo đợt. Khi người dùng bấm xem trước hoặc lưu, ứng dụng xử lý nốt nội dung đang chờ.
- Khởi động dùng nền sáng/tối của Android và nạp chế độ giao diện, ngôn ngữ từ DataStore ở luồng nền trước khung hình nội dung đầu tiên. Nếu chủ đề ứng dụng khác hệ thống, nền khởi động của Android vẫn theo hệ thống. Baseline Profile được viết theo các điểm vào của ứng dụng và năm tab, sau đó được R8 xử lý khi đóng gói.

## Cách đo

Dùng cùng máy ảo Android 14 x86_64, màn hình 1080 × 2340, chạy bản Release trước và sau thay đổi. Cài đè bằng `adb install -r`, không xóa dữ liệu. Dữ liệu thử được tạo riêng trong một tệp `.skdb` kiểu cũ chứa `statistic.data` giả lập có hai bảng 1.083 mục, tổng cộng 490.948 byte JSON trước mã hóa. Không dùng tài khoản hoặc save của người dùng.

- Khởi động lạnh được tính bằng trung vị mười lần `adb shell am start -W -S -n com.dmedit.app/.MainActivity` sau một lần mở ban đầu. Chỉ nhận mẫu có `LaunchState: COLD` và `Activity: com.dmedit.app/.MainActivity`. Các lần mở dẫn tới màn hình xin quyền của Android đã bị loại. Đã cấp tạm quyền quản lý tệp cho ứng dụng trên máy ảo thử nghiệm riêng để đo cả hai bản trong cùng điều kiện, rồi trả về mặc định. Thời gian này chưa bao gồm chờ cấp Root và quét tài khoản.
- Chuyển qua năm tab ba vòng, vuốt lên sáu lần trong Visual Form và nhập một đợt 50 ký tự trong Raw. Mỗi thao tác được đo riêng bằng `adb shell dumpsys gfxinfo com.dmedit.app reset` rồi `adb shell dumpsys gfxinfo com.dmedit.app framestats`. Báo cáo dùng tổng số khung, tỷ lệ Janky frames và P95 mà Android thống kê. Một đợt gõ ngắn có ít khung hình nên kết quả dễ dao động.
- Đo 20 lần gọi helper qua ADB trên thư mục có 40 tệp mẫu. Trung vị 31,5 ms, lớn nhất 33,5 ms. Đã đối chiếu đầu ra của helper, lệnh dự phòng Toybox và dấu thời gian. Phép đo này bao gồm thời gian gọi ADB, chưa đo toàn bộ hàm `listDirectory()` qua Root trong ứng dụng.

## Kết quả trên máy ảo

| Phép thử | Bản giao diện v1.4.0 trước tối ưu | APK sau tối ưu | Đánh giá |
|---|---|---|---|
| Chuyển năm tab | 11/650 khung giật (1,69%), P95 24 ms | 6/650 (0,92%), P95 25 ms | Giảm số khung giật, P95 còn cao |
| Cuộn Visual Form với 1.083 mục mỗi bảng | 11/314 (3,50%), P95 18 ms | 5/326 (1,53%), P95 18 ms | Đạt mức dưới 3%, P95 chưa đạt 16,6 ms |
| Gõ Raw từng phím | 4/366 (1,09%), P95 26 ms | 2/347 (0,58%), P95 18 ms | Đạt mức dưới 3%, P95 chưa đạt 16,6 ms |
| Gửi 50 ký tự một đợt vào Raw | 6/23 (26,09%), P95 18 ms | 6/13 (46,15%), P95 32 ms | Cùng 6 khung giật, tỷ lệ và P95 tăng. Cần kiểm tra thêm với nhiều đợt nhập nhanh |
| Khởi động lạnh | 583,5 ms | 552 ms | Giảm 31,5 ms (5,4%), chưa đạt 25% |

**Giữ trạng thái và hoàn tác.** Mở nhóm Tiền tệ, chuyển sang Cài đặt, quay lại Sửa nhanh. Nhóm vẫn mở, vị trí tiêu đề giữ nguyên ở y = 681–739 px. Khi gửi 40 phím số liên tiếp với khoảng nghỉ 120 ms giữa hai lệnh ADB, kiểm tra cây giao diện xác nhận cả hai bản nhận đủ 40 ký tự. Trên APK mới, nhấn Hoàn tác một lần đưa tài liệu về trạng thái chưa sửa. Bản cũ vẫn báo đã sửa. Không bấm lưu.

**Khởi động lạnh.** Kết quả `TotalTime` tính bằng mili giây, theo thứ tự chạy sau khi bỏ một lần mở đầu cho mỗi bản.

- Trước tối ưu — 573, 623, 635, 595, 567, 552, 594, 559, 571, 617.
- Sau tối ưu — 552, 539, 552, 553, 549, 530, 545, 573, 571, 568.

## Kiểm thử hồi quy và đóng gói

- 56/56 kiểm thử Kotlin/JVM đạt, không bỏ qua. Gồm 45 kiểm thử cũ và 11 kiểm thử mới cho nhận diện tệp, hai bộ đọc metadata, đổi UID, cache, vá và ghép bản nháp, kiểm tra lại snapshot và nhập liệu.
- 9/9 kiểm thử Rust đạt. Giữ nguyên thư viện gốc và helper có sẵn, không biên dịch lại NDK.
- Release đã qua R8, kiểm tra chữ ký bằng `apksigner`, manifest bằng `aapt2` và nội dung APK. Có `baseline.prof`, `baseline.profm`, bốn thư viện và bốn helper cho arm64-v8a, armeabi-v7a, x86 và x86_64. Manifest chỉ truy vấn hai gói Soul Knight, không yêu cầu `QUERY_ALL_PACKAGES`.
- Tên ứng dụng `npdmVNEditor`, gói `com.dmedit.app`, phiên bản `1.4.0`, mã phiên bản `14`. Cài đè thành công bằng cùng chứng thư Android Debug. Bản cũ và mới có cùng mã phiên bản nên dùng mã băm để phân biệt.

| Tệp hoặc chứng thư | SHA-256 |
|---|---|
| `npdmVNEditor_v1.4.0_Perf.apk` | `C9ACC03655E728DA7D8C01253C0BD948720B9F9A7D18836EFD8170CCCB9C8B47` |
| `npdmVNEditor_v1.4.0_UI.apk` | `A77E7F72B3DAC0C553F91811EEDF49A45CE691A081B64532752DF89987AC0C4A` |
| Chứng thư ký chung | `6C9EE2CEA24697D5875A39B6662D139E01556BB12AA3BD759B3F78E1AFDFDDD6` |

## Các phép đo còn thiếu trước khi phát hành

Máy thử không cấp Root cho ứng dụng và không đăng nhập Soul Knight. Cần kiểm tra trực tiếp trên thiết bị có Root hoặc LDPlayer dùng dữ liệu thử tách biệt.

1. Đo từ khi gọi `listDirectory()` đến khi nhận đủ 40 mục, tính cả phân tích JSON, nhận diện tệp và sắp xếp. Đếm số lần thực thi Root thừa khi chuyển tab.
2. Đo 20 lần đưa ứng dụng từ nền về trước, gồm đổi tài khoản khi đã ghim UID thủ công. Kiểm thử JVM đã mô phỏng 20 lượt đổi UID nhưng chưa xác minh trên tài khoản thực.
3. So sánh Xem trước và Áp dụng Full Offline với tám tệp, cùng trạng thái ban đầu và thiết lập sao lưu. Chưa có kết quả để xác nhận mức giảm 65%.
4. Đo thêm thời gian khởi động, P95 và nhập nhanh trên điện thoại và LDPlayer. Chưa đủ cơ sở xác nhận 60 fps ổn định hoặc đạt toàn bộ tiêu chí phát hành.
