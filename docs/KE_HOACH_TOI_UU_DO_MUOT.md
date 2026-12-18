# Kế hoạch tối ưu độ mượt mà npdmVNEditor (Chuyên biệt Soul Knight)

**Ngày chốt kế hoạch:** 17/12/2026 · **Mốc đối chiếu:** [v1.4.0](../app/build.gradle.kts#L18) (`versionCode 14`) · **Trò chơi mục tiêu:** Soul Knight 8.8.1
**Tiến độ ngày 18/12/2026** · Đã triển khai bốn pha trên nhánh mã v1.4.0. Các dấu chọn bên dưới ghi nhận thay đổi mã nguồn. [Kết quả kiểm thử và các chỉ tiêu cần đo tiếp](KET_QUA_TOI_UU_DO_MUOT.md) được theo dõi riêng.

---

## Quyết định đã chốt

1. **Chuyên biệt 100% cho Soul Knight:** Giữ lại toàn bộ thành phần phục vụ Soul Knight — tự động nhận diện 2 gói chuẩn (`com.ChillyRoom.DungeonShooter` và `com.chillyroom.dungeonshooter.kt`), hỗ trợ đầy đủ cả định dạng mới (`.data.new`/`.data.rij`) lẫn cũ (`.data`), giữ tính năng **Cập nhật Preset Soul Knight JSON** (cho các bản cập nhật game tương lai) và tương thích ngược hoàn toàn với `.skdb` cũ cùng lịch sử hoàn tác. Gỡ bỏ toàn bộ hạ tầng đa-game thừa (`Otherworld Legends`, `Generic Unity`, quét toàn bộ ứng dụng `pm list packages -3`, menu chọn/nhập profile đa-game).
2. **Hiệu ứng chuyển động mượt nhẹ:** Dùng chuyển cảnh tiết chế (`Crossfade` ~160 ms khi chuyển tab, `AnimatedVisibility` ~160–180 ms khi mở/đóng nhóm tùy chỉnh, `animateScrollToItem` khi cuộn đầu trang), tối ưu GPU/Compose để duy trì ổn định 60 fps trên cả điện thoại Android và giả lập LDPlayer.
3. **Chiến lược build gọn & an toàn:** Tận dụng sẵn binary `dmedit-helper` đã có subcommand `ls` (4 ABI) và gom xử lý JSON một lượt + song song hóa bằng Kotlin kết hợp kiểm chứng qua lõi Rust sẵn có — không cần biên dịch lại Rust NDK trừ khi có yêu cầu riêng.

---

## 1. Tóm tắt các điểm nghẽn hiện tại & Mức cải thiện mục tiêu

| Điểm nghẽn trên `v1.4.0` | Căn cứ mã nguồn | Giải pháp chuyên biệt Soul Knight | Mục tiêu cải thiện |
|---|---|---|---|
| Cả 4 màn hình đều chạy `pm list packages -3` qua `su` | [SoulKnightQuickPatchEngine.kt](../core/shell/src/main/kotlin/com/dmedit/core/shell/SoulKnightQuickPatchEngine.kt#L425), [ExplorerViewModel.kt](../feature/explorer/src/main/kotlin/com/dmedit/feature/explorer/ExplorerViewModel.kt#L72), [BackupsViewModel.kt](../feature/backups/src/main/kotlin/com/dmedit/feature/backups/BackupsViewModel.kt#L75), [SpooferViewModel.kt](../feature/spoofer/src/main/kotlin/com/dmedit/feature/spoofer/SpooferViewModel.kt#L53) | Chỉ kiểm tra đích danh 2 gói Soul Knight bằng `PackageManager` (`<queries>`) / kiểm tra thư mục trực tiếp | Bỏ **100%** độ trễ ~200–500 ms ở cả 4 tab; gỡ quyền `QUERY_ALL_PACKAGES` |
| Mỗi tab tự probe Root, quét `/files`, đọc `playerprefs.xml` độc lập | Cả 5 ViewModel của 5 tab chính | Hợp nhất về **`SoulKnightSessionStore` (Singleton)** dùng chung toàn ứng dụng | Chuyển tab hiện dữ liệu **< 5 ms**, không quét trùng |
| `listDirectory()` chạy **~81 lệnh `su`** (`ls` + `stat` + `ls -Z` từng tệp) + **40 lần JNI** encode `GameProfile` & compile Regex | [AndroidRootBackend.kt](../core/shell/src/main/kotlin/com/dmedit/core/shell/AndroidRootBackend.kt#L65-L174), [RustCoreEngine.kt](../core/native-bridge/src/main/kotlin/com/dmedit/core/nativebridge/RustCoreEngine.kt#L71-L76), [codec.rs](../rust/crates/dmedit-core/src/codec.rs#L27-L36) | Dùng sẵn `dmedit-helper ls <dir>` (**1 lệnh `su`**) + `SoulKnightFileMatcher` biên dịch Regex sẵn trong Kotlin | Mở `/files` từ ~1,5–3 s → **< 150 ms** (**nhanh hơn 10–20×**) |
| Chuyển tab hủy Compose tree, vẽ lại bitmap banner và bắn lại `ON_RESUME` (quét 2 lần khi chọn UID thủ công) | [MainActivity.kt](../app/src/main/kotlin/com/dmedit/app/MainActivity.kt#L347-L380), [TwilightBanner.kt](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/TwilightBanner.kt#L23-L41), [QuickModViewModel.kt](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/QuickModViewModel.kt#L149-L213) | Giữ trạng thái 5 tab bằng `SaveableStateHolder` + cache bitmap/`Brush` + chỉ quét nhẹ theo `mtime/size` khi Activity thực sự quay lại từ nền | Chuyển tab **60 fps**, giữ vị trí cuộn; quay lại từ game **~30–60 ms** khi chưa đổi save |
| Visual Form đặt 120–400 dòng nhập liệu trong 1 `Card` của `LazyColumn` + copy `.toMap()` mỗi lần recompose | [VisualFormEditorPane.kt](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/VisualFormEditorPane.kt#L311-L888), [RustCoreEngine.kt](../core/native-bridge/src/main/kotlin/com/dmedit/core/nativebridge/RustCoreEngine.kt#L336-L339) | Phẳng hóa toàn bộ danh mục trực tiếp lên 1 `LazyColumn` có `key` + `contentType`; bỏ `.toMap()`; debounce tìm kiếm & nhập số | Cuộn **60 fps** cả với danh sách 1.083 vũ khí |
| Sora Editor copy 500 KB text trên Main Thread & đẩy undo mỗi phím; không `release()`; `RustDocumentSession` parse trên Main Thread | [DualEditorScreen.kt](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/DualEditorScreen.kt#L626-L785), [DualEditorViewModel.kt](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/DualEditorViewModel.kt#L148-L260) | Debounce `ContentChangeEvent` (350 ms) + gộp lịch sử undo + `onRelease { release() }` + khởi tạo session ngoài Main Thread | Gõ JSON/XML mượt, không rò rỉ bộ nhớ |
| `previewPlan()` gọi ~18–20 lượt JNI tuần tự riêng cho `game.data` + 2 lần parse thừa trong `SaveDraft` + 3 lần full scan lúc Áp dụng | [SoulKnightQuickPatchEngine.kt](../core/shell/src/main/kotlin/com/dmedit/core/shell/SoulKnightQuickPatchEngine.kt#L493-L1290), [SaveDraft.kt](../core/shell/src/main/kotlin/com/dmedit/core/shell/SaveDraft.kt#L54-L60), [SaveCoordinator.kt](../core/shell/src/main/kotlin/com/dmedit/core/shell/SaveCoordinator.kt#L129-L149) | Gom vá 1-pass trên `LinkedHashMap` (bảo toàn thứ tự khóa) + xử lý song song các shard độc lập trên `Dispatchers.Default` + quét nhẹ khi commit | Giảm **≥ 65%** thời gian bấm **Xem trước** & **Áp dụng** |
| Khởi tạo sớm Hilt graph ở `Application.onCreate()`, disk I/O trên Main Thread, chưa có màu nền splash theo Dark/Light | [DmeditApplication.kt](../app/src/main/kotlin/com/dmedit/app/DmeditApplication.kt), [BackupsViewModel.kt](../feature/backups/src/main/kotlin/com/dmedit/feature/backups/BackupsViewModel.kt), [SettingsViewModel.kt](../feature/settings/src/main/kotlin/com/dmedit/feature/settings/SettingsViewModel.kt), [themes.xml](../app/src/main/res/values/themes.xml) | `dagger.Lazy` + chuyển 100% I/O sang `Dispatchers.IO` + đồng bộ `windowBackground` Light/Dark + `profileinstaller` / Baseline Profile | Giảm **≥ 25%** thời gian khởi động lạnh, không lóe sai theme |

---

## 2. Kiến trúc trạng thái dùng chung cho Soul Knight

```mermaid
flowchart TD
    ACT["MainActivity<br/>• SaveableStateHolder giữ 5 tab<br/>• Crossfade mượt nhẹ 160 ms<br/>• Theo dõi ON_PAUSE → ON_RESUME thật"] -->|Quay lại từ Soul Knight| STORE
    STORE["SoulKnightSessionStore (Singleton)<br/>• RootInfo & gói Soul Knight (.DungeonShooter / .kt)<br/>• Danh sách /files (1 lệnh dmedit-helper ls)<br/>• Cache playerprefs.xml (theo mtime + size)<br/>• Cache heroes/pets & PresetCounts<br/>• Active UID & Manual UID"]
    STORE --> QM["Tab Sửa nhanh (QuickMod)"]
    STORE --> EX["Tab Tệp Save (Explorer)"]
    STORE --> BK["Tab Sao lưu (Backups)"]
    STORE --> SP["Tab Spoofer"]
    STORE --> ST["Tab Cài đặt (Settings)"]
```

---

## 3. Lộ trình triển khai chi tiết (4 Pha)

### Pha 1 · Chuyên biệt Soul Knight, Root Shell 1-lệnh & Cache dùng chung

- [x] **1.1. Dọn hạ tầng đa-game thừa**
  - Xóa `app/src/main/assets/profiles/generic_unity/` và `app/src/main/assets/profiles/otherworld_legends/`.
  - Cập nhật [AndroidManifest.xml](../app/src/main/AndroidManifest.xml): thay `QUERY_ALL_PACKAGES` bằng khối `<queries>` đích danh `com.ChillyRoom.DungeonShooter` và `com.chillyroom.dungeonshooter.kt`.
  - Tinh gọn [ProfileRepository.kt](../core/shell/src/main/kotlin/com/dmedit/core/shell/ProfileRepository.kt): nạp duy nhất và cache vĩnh viễn `getSoulKnightBundle()`, cache `loadVisualSchema`, `loadItemCatalog` (19 KB) và `loadPresetPack` (86 KB) theo `(relativePath, presetRevision)`. Giữ nguyên đầy đủ luồng `preset_overrides` (nhập JSON / quét save máy / khôi phục mặc định).
  - Bỏ các lời gọi `listInstalledPackages()` (`pm list packages -3`) ở cả 4 ViewModel/Engine; thay bằng `resolveSoulKnightPackages()` kiểm tra trực tiếp 2 gói Soul Knight (< 1 ms).
  - Tinh gọn giao diện [ExplorerScreen.kt](../feature/explorer/src/main/kotlin/com/dmedit/feature/explorer/ExplorerScreen.kt) (gỡ menu `Chọn Game Profile` và hộp thoại chọn app toàn máy; thêm chip lọc nhanh theo **UID hiện tại** và bộ chọn 2 gói Soul Knight chỉ hiện khi cài song song cả 2) và [SettingsScreen.kt](../feature/settings/src/main/kotlin/com/dmedit/feature/settings/SettingsScreen.kt) (gỡ card `Game Profiles đã nạp / Nhập Profile`, giữ nguyên chẩn đoán Root/Soul Knight và card **Cập nhật Preset Soul Knight**).
- [x] **1.2. Tối ưu `AndroidRootBackend` & `SoulKnightFileMatcher`**
  - Sửa `listDirectory()` trong [AndroidRootBackend.kt](../core/shell/src/main/kotlin/com/dmedit/core/shell/AndroidRootBackend.kt#L65-L120): gọi `$helper ls <dir>` (**1 lệnh `su`**) đọc trọn danh sách tệp & metadata JSON; fallback 1 lệnh `toybox stat -c '%a|%u|%g|%s|%F|%n'`; không gọi `ls -Z` khi liệt kê thư mục.
  - Sửa `statFile(path, includeSelinux = false)`: chỉ lấy SELinux context khi cần ghi tệp.
  - Sửa `writeBytesTransactional()`: chỉ gọi `statFile(parentDir)` / `statFile(grandParentDir)` khi `existingStat == null` hoặc `existingStat.uid == 0` hoặc thiếu SELinux context.
  - Thêm `listFileNamesByMtimeFast(dirPath)` (1 lệnh `ls -1t -p`) dùng chung cho phát hiện tệp + thứ tự mtime.
  - Tạo `SoulKnightFileMatcher` (biên dịch sẵn danh sách Regex Soul Knight 1 lần trong Kotlin) thay thế 40 lần gọi JNI `matchFileRule`; cache chuỗi JSON của `GameProfile` trong [RustCoreEngine.kt](../core/native-bridge/src/main/kotlin/com/dmedit/core/nativebridge/RustCoreEngine.kt#L71-L99).
- [x] **1.3. Hợp nhất `SoulKnightSessionStore` & sửa quét lại khi quay lại ứng dụng**
  - Tạo `SoulKnightSessionStore` chia sẻ trạng thái Soul Knight cho cả 5 tab (Root, gói đang dùng, UID, danh sách `/files`, snapshot `playerprefs.xml` cache theo `mtime + size`, danh sách hero/pet và `PresetCounts`).
  - Tách bước quét nhẹ `scanTargetState()` (1 lệnh `ls -1t -p` + kiểm tra `mtime/size` của `playerprefs.xml`): khi quay lại từ Soul Knight mà không có tệp nào thay đổi, hoàn tất trong **~30–60 ms** mà không đọc/giải mã lại `game.data`.
  - Sửa [QuickModViewModel.kt](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/QuickModViewModel.kt#L149-L213) để không gọi `scan()` 2 lần khi có `manualSelectedUid`; chỉ chạy `onAppResumed()` khi `MainActivity` thực sự quay lại từ nền (không kích hoạt khi chuyển tab nội bộ).
- [x] **1.4. Chuyển 100% Disk I/O khỏi Main Thread**
  - Đưa toàn bộ `storagePaths.*`, `mkdirs()`, `delete()`, `deleteRecursively()`, `exists()`, `contentResolver.openInputStream(...)` sang `Dispatchers.IO` ở [BackupsViewModel.kt](../feature/backups/src/main/kotlin/com/dmedit/feature/backups/BackupsViewModel.kt), [SettingsViewModel.kt](../feature/settings/src/main/kotlin/com/dmedit/feature/settings/SettingsViewModel.kt), [SpooferViewModel.kt](../feature/spoofer/src/main/kotlin/com/dmedit/feature/spoofer/SpooferViewModel.kt).
  - `BackupsViewModel`: cache metadata `inspectBackup` theo `(filePath, lastModified, sizeBytes)`; tải lười `availableGameFiles` khi mở hộp thoại tạo backup; xóa 1 bản sao lưu cập nhật trực tiếp list trong RAM.
  - `SettingsViewModel`: dùng `forceReprobe = false` khi vào tab Cài đặt (chỉ reprobe khi bấm nút Làm mới hoặc đổi cấu hình Toybox).

---

### Pha 2 · Tối ưu Jetpack Compose — Hiệu ứng mượt nhẹ & Cuộn 60 fps

- [x] **2.1. Giữ trạng thái 5 tab & tối ưu Root Composition**
  - [MainActivity.kt](../app/src/main/kotlin/com/dmedit/app/MainActivity.kt): bọc `TabContent` bằng `rememberSaveableStateHolder()` + `Crossfade(targetState = activeTab, animationSpec = tween(160))` để chuyển tab mượt nhẹ và giữ nguyên vị trí cuộn/nhóm mở.
  - Chỉ collect `darkThemeModeFlow.distinctUntilChanged()` ở `MainActivity.setContent` (không collect toàn bộ `AppSettings` ở cấp root).
  - [DmeditTheme.kt](../app/src/main/kotlin/com/dmedit/app/ui/theme/DmeditTheme.kt): chuyển cập nhật màu thanh hệ thống từ `SideEffect` sang `LaunchedEffect(darkTheme)`.
- [x] **2.2. Tối ưu đồ họa `TwilightBanner` & màn hình `QuickModScreen`**
  - [TwilightBanner.kt](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/TwilightBanner.kt): cache singleton `ImageBitmap` (vẽ 1 lần duy nhất) và chuyển sang `Modifier.drawWithCache` để cache toàn bộ `Brush` gradient theo kích thước.
  - [QuickModScreen.kt](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/QuickModScreen.kt) & [QuickModComponents.kt](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/QuickModComponents.kt):
    - Chuyển vùng nội dung cuộn sang `LazyColumn` có `key` + `contentType`, tách `overview` và `options` thành các `@Composable` độc lập.
    - Truyền lát cắt trạng thái (slice) riêng cho 4 card tùy chỉnh để sửa 1 mục chỉ recompose đúng card đó.
    - `CurrencyCheckRow`: giữ trạng thái text mượt khi đang gõ + debounce nhẹ (150 ms) trước khi cập nhật plan & `CloudSafetyAuditCard`.
    - Hiệu ứng mượt nhẹ: `AnimatedVisibility` (`expandVertically` + `fadeIn` ~180 ms) cho `EditGroup` và `ImportantNotesCard`; `animateScrollToItem(0)` khi cuộn lên đầu trang.
    - Tối ưu `QuickModPlan.selectedCount` không cấp phát `listOf(...)`; `remember` cho `SimpleDateFormat` và `String.format`.
- [x] **2.3. Cấu hình Compose Stability & tối ưu danh sách `Explorer` / `Backups`**
  - Thêm tệp `compose_compiler_config.conf` dùng chung khai báo ổn định cho các model bất biến ở `com.dmedit.core.model.*`, `com.dmedit.core.shell.*`, `kotlinx.serialization.json.*` và gắn vào `composeCompiler` trong `app` + 5 module `feature:*`.
  - [ExplorerViewModel.kt](../feature/explorer/src/main/kotlin/com/dmedit/feature/explorer/ExplorerViewModel.kt) & [ExplorerScreen.kt](../feature/explorer/src/main/kotlin/com/dmedit/feature/explorer/ExplorerScreen.kt): tính sẵn `visibleEntries` 1 lần (không lọc 2 lần qua computed getter), `remember` metadata từng dòng và bổ sung `contentType` cho mọi `LazyColumn` ở `Explorer`, `Backups` và các hộp thoại.

---

### Pha 3 · Tối ưu `DualEditor` / `VisualForm` & Tăng tốc `QuickPatch`

- [x] **3.1. Phẳng hóa `VisualFormEditorPane` về 1 `LazyColumn` duy nhất**
  - [VisualFormEditorPane.kt](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/VisualFormEditorPane.kt): chuyển `InventoryGridCard`, `NestedPairListCard`, và `AutoGeneratedJsonForm` từ `.forEach` trong 1 `Card` thành các item phẳng trực tiếp trên `LazyColumnScope` có `key` và `contentType` riêng.
  - [RustCoreEngine.kt](../core/native-bridge/src/main/kotlin/com/dmedit/core/nativebridge/RustCoreEngine.kt#L336-L339): sửa `JsonTreeReader.readObjectMap` trả về trực tiếp `target as? JsonObject ?: emptyMap()` (bỏ `.toMap()` copy hàng nghìn phần tử mỗi lần recompose).
  - Chỉ tính `firstMatchingSection` 1 lần khi mở tệp (`remember(schema?.id)`); debounce tìm kiếm (150 ms) và debounce nhập số (250 ms).
- [x] **3.2. Tối ưu `SoraCodeEditorPane` & `DualEditorViewModel`**
  - [DualEditorScreen.kt](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/DualEditorScreen.kt#L626-L785): debounce `ContentChangeEvent` (350 ms) + gộp lịch sử undo; bổ sung `onRelease = { it.release() }`; debounce `FindReplaceBar` (200 ms).
  - [DualEditorViewModel.kt](../feature/editor/src/main/kotlin/com/dmedit/feature/editor/DualEditorViewModel.kt) & [RustDocumentSession.kt](../core/native-bridge/src/main/kotlin/com/dmedit/core/nativebridge/RustDocumentSession.kt): khởi tạo `RustDocumentSession` trong `Dispatchers.Default`; tải song song `schema/catalog/presets` và tải bất đồng bộ `inspectNewFormatConflict` sau khi tệp đã hiển thị; bỏ gọi `validate()` thừa sau mỗi patch Visual Form.
- [x] **3.3. Gom 1-pass & song song hóa `SoulKnightQuickPatchEngine`**
  - [SoulKnightQuickPatchEngine.kt](../core/shell/src/main/kotlin/com/dmedit/core/shell/SoulKnightQuickPatchEngine.kt#L493-L1290):
    - Gom toàn bộ thao tác vá của từng tệp shard (`game.data`, `item_data`, `statistic`, `season_data`, `escape_season_data`, `monsrise_data`, `misc_data`) thành **1 lượt cập nhật trên `LinkedHashMap`** (giữ nguyên thứ tự khóa) rồi gọi Rust `validateAndMinifyJson` + `encryptAndVerifyRoundTrip` **1 lần/tệp**.
    - Chạy song song quy trình `decrypt → patch → validate/minify → encrypt + round-trip → diff` cho các shard độc lập trên `Dispatchers.Default` (các hàm JNI trong `dmedit-jni` là stateless/thread-safe).
  - [SaveDraft.kt](../core/shell/src/main/kotlin/com/dmedit/core/shell/SaveDraft.kt): truyền sẵn `JsonObject` trước/sau vào `putJson` để bỏ 2 lần `Json.parseToJsonElement(...)` dư thừa; phân trang hiển thị `SavePreviewDialog` khi 1 tệp có > 200 thay đổi.
  - [QuickRollbackStore.kt](../core/shell/src/main/kotlin/com/dmedit/core/shell/QuickRollbackStore.kt) & [SaveCoordinator.kt](../core/shell/src/main/kotlin/com/dmedit/core/shell/SaveCoordinator.kt): cache kết quả kiểm tra SHA-256 snapshot theo `(path, size, mtime)` cho UI hiển thị danh sách (vẫn kiểm tra trực tiếp trên đĩa khi thực thi khôi phục/phục hồi); dùng `scanTargetState()` nhẹ trong `SaveCoordinator.commit`.

---

### Pha 4 · Tối ưu Khởi động lạnh (Cold Start) & Baseline Profile

- [x] **4.1. Khởi tạo lười ở `DmeditApplication`**
  - [DmeditApplication.kt](../app/src/main/kotlin/com/dmedit/app/DmeditApplication.kt): chuyển sang `dagger.Lazy<SoulKnightQuickPatchEngine>` và chỉ gọi `saves.get().recoverPending()` bên trong `Dispatchers.IO`.
- [x] **4.2. Chống lóe sai Theme & Ngôn ngữ khi mở ứng dụng**
  - Cấu hình [themes.xml](../app/src/main/res/values/themes.xml) và thêm `values-night/themes.xml` với `android:windowBackground` trùng màu nền Light (`#F5F6FB`) và Dark (`#10131E`).
  - Dùng bộ đệm đồng bộ nhẹ cho `darkThemeMode` & `language` để khung hình Compose đầu tiên hiển thị đúng ngay chủ đề và ngôn ngữ người dùng đã chọn.
- [x] **4.3. Baseline Profile & Rà soát R8**
  - Tích hợp `androidx.profileinstaller` và Baseline Profile cho đường nóng khởi động và 5 tab chính để giảm giật khung hình lần chạy đầu sau khi cài mới/cập nhật APK.
  - Kiểm tra [proguard-rules.pro](../app/proguard-rules.pro) giữ an toàn toàn bộ `@Serializable` DTO, JNI bridge và đủ 4 ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`).

---

## 4. Bất biến an toàn bắt buộc giữ nguyên

1. **Strict UID Lock:** Không bao giờ chạm tệp mặc định không có UID khi đã phát hiện UID đăng nhập; đường dẫn quét nhẹ vẫn kiểm tra `playerprefs.xml` + mtime để phát hiện 100% lần đổi tài khoản.
2. **Format Sync & 1.038+ vũ khí:** Mọi ghi `game.data` đều qua `SoulKnightFormatSyncer.syncGameDataToPlayerPrefs(...)`; mở khóa vũ khí bàn rèn/hầm luôn vá đồng thời `$.object2ObtainTime` (`>= 8`) và `$.StatisticsData.WeaponGameStatisticData._weaponUsedTimes`.
3. **Round-Trip & Atomic Write:** Giữ nguyên kiểm tra `decrypt(encrypt(plain)) == plain` và đọc lại byte xác thực trên đĩa sau ghi.
4. **Cài đè tương thích ngược:** Giữ nguyên `applicationId`, chứng thư ký, định dạng `.skdb` cũ/mới và lịch sử `quick_rollbacks`.
5. **An toàn dữ liệu máy ảo/thiết bị:** Chỉ cài đè bằng `adb install -r` khi đo kiểm giao diện, không xóa dữ liệu app hay ghi đè save thật.

---

## 5. Tiêu chí nghiệm thu trước khi phát hành

| Chỉ số | Phương pháp đo | Ngưỡng đạt |
|---|---|---|
| Mở thư mục `/files` (~40 tệp) | Đo thời gian thực thi `listDirectory()` | **< 150 ms** (giảm ≥ 85%) |
| Chuyển đổi 5 tab | Đo frame time + kiểm tra giữ vị trí cuộn | **0 lệnh Root thừa**, giữ đúng vị trí cuộn, **≤ 16,6 ms/frame** |
| Quay lại từ Soul Knight (`ON_RESUME`) | Trung vị 20 lần (có đổi UID thật & UID thủ công) | Giảm **≥ 60%** thời gian sẵn sàng; bắt đúng **20/20** lần đổi UID |
| Xem trước & Áp dụng (gói Full Offline, 8 shard) | Đo tổng thời gian xử lý | Giảm **≥ 65%** thời gian chờ |
| Cuộn Visual Form (1.083 vũ khí) & gõ Raw Editor | `adb shell dumpsys gfxinfo com.dmedit.app framestats` | Janky frames **< 3%**, P95 frame time **≤ 16,6 ms** |
| Khởi động lạnh (Cold Start) | `adb shell am start -W -S com.dmedit.app/.MainActivity` | Giảm **≥ 25%** `TotalTime`, không lóe sai theme/ngôn ngữ |
| Kiểm thử hồi quy & đóng gói | Toàn bộ JVM tests (45+ test cũ + test mới cho cache, `SoulKnightFileMatcher`, batch patch), Rust tests (`cargo test`), kiểm chứng APK Release 4 ABI (`apksigner` / `aapt2` / SHA-256) | **100% đạt**, không lỗi R8/JNI |
