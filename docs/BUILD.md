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

## Tạo bản Web/PWA cho iOS (Rust -> WebAssembly + Vite)

```powershell
$env:RUSTFLAGS = "--remap-path-prefix=$env:USERPROFILE=/build"
cargo +stable-x86_64-pc-windows-gnullvm build --manifest-path rust/Cargo.toml -p dmedit-wasm --release --target wasm32-unknown-unknown --locked
wasm-bindgen --target web --out-dir web-ios/src/wasm --out-name dmedit_wasm rust/target/wasm32-unknown-unknown/release/dmedit_wasm.wasm
Set-Location web-ios
npm ci
npm run build
```

Tệp tĩnh xuất bản nằm trong `web-ios/dist/`.

## Kiểm thử

```powershell
.\gradlew.bat testDebugUnitTest --no-daemon --no-parallel
cargo +stable-x86_64-pc-windows-gnullvm test --manifest-path rust/Cargo.toml -p dmedit-core -p dmedit-root-helper --locked
```
