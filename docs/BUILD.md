# Biên dịch trên Windows

Dùng JDK 17 và Android SDK 34. Chạy các lệnh PowerShell từ thư mục gốc của dự án.

Kho mã nguồn đã có thư viện native cho bốn kiến trúc. Nếu sửa mã Rust, hãy cài Android NDK và các target Android, rồi chạy lệnh sau trước khi tạo APK.

```powershell
.\rust\scripts\build-android-libs.ps1 -Toolchain stable-x86_64-pc-windows-gnullvm
```

## Tạo APK

```powershell
.\gradlew.bat :app:assembleRelease --no-daemon --no-parallel
```

APK nằm trong `app/build/outputs/apk/release/`.

## Kiểm thử

```powershell
.\gradlew.bat testDebugUnitTest --no-daemon --no-parallel
cargo +stable-x86_64-pc-windows-gnullvm test --manifest-path rust/Cargo.toml --workspace --locked
```
