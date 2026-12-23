# ❄️ Frostify — Quản lý & Ngủ đông ứng dụng chạy nền (Rust + Kotlin)

**Frostify** là ứng dụng quản lý và đóng các ứng dụng chạy nền trên Android (lấy cảm hứng từ **Greenify**), được thiết kế lại hoàn toàn cho **Android hiện đại (Android 11 – Android 15/16, API 26–35)** với kiến trúc kết hợp **Rust (JNI Native Core)** và **Kotlin (Jetpack Compose Material 3)**.

---

## ✨ Điểm nổi bật

1. **Bốn chế độ thực thi linh hoạt (Mặc định không can thiệp hệ thống)**:
   - 🛡️ **Trợ lý Trợ năng (Mặc định — Khuyên dùng)**: Không cần Root, không cần máy tính hay ADB, không can thiệp sâu hệ thống. Tự động mở trang Thông tin ứng dụng và nhấn *"Buộc dừng"* siêu nhanh dưới lớp **Màn phủ băng mờ (`TYPE_ACCESSIBILITY_OVERLAY`)** êm mắt (không cần xin quyền vẽ đè `SYSTEM_ALERT_WINDOW`).
   - ⚡ **Shizuku Tăng tốc (ADB — Không cần Root)**: Tích hợp chuẩn **Shizuku v13 `UserService` (AIDL)** chính thức (không dùng reflection hidden-API nên tương thích hoàn toàn Android 14/15/16). Đóng hàng loạt ứng dụng nền âm thầm dưới **< 0.2 giây**.
   - 🔥 **Quyền Root Cao Nhất (Superuser — Magisk / KernelSU / KernelSU-Next / APatch)**:
     - Nhận diện thụ động thông minh (không tự bật hộp thoại xin quyền `su` làm phiền người dùng không Root).
     - Thực thi hàng loạt trong **một phiên `su` (`uid=0`) duy nhất** (< 0.08 giây) bằng kịch bản POSIX chống chèn lệnh do nhân **Rust** sinh ra.
     - Hỗ trợ độc quyền **Ngủ đông sâu (Deep Freeze AppOps)**: Khóa `RUN_ANY_IN_BACKGROUND`, `RUN_IN_BACKGROUND`, `WAKE_LOCK` và chuyển gói vào `restricted` Standby Bucket — ngăn chặn triệt để các ứng dụng cứng đầu tự thức dậy ngầm nhưng **vẫn giữ nguyên biểu tượng ứng dụng trên màn hình chính** (tự động khôi phục quyền ngay khi bạn bỏ chọn hoặc thêm vào Danh sách trắng).
   - ✨ **Tự động Thông minh (Hybrid)**: Tự động ưu tiên bậc cao nhất sẵn có trên thiết bị: **`Root ➔ Shizuku ➔ Trợ lý Trợ năng`**.

2. **Nhân xử lý gốc bằng Rust (`rust-core` -> `libfrostify_core.so`)**:
   - **`meminfo.rs`**: Đọc trực tiếp `/proc/meminfo` ở tầng native không tạo rác bộ nhớ JVM để theo dõi áp lực RAM & Swap theo thời gian thực.
   - **`accessibility_fsm.rs`**: Máy trạng thái hữu hạn (FSM) khớp nút Trợ năng đa giao diện (**AOSP/Pixel, Samsung OneUI 4–7, Xiaomi MIUI/HyperOS, OPPO ColorOS/RealmeUI/OxygenOS**) hỗ trợ tiếng Việt, tiếng Anh và đa ngôn ngữ. Tích hợp **chốt chặn an toàn cứng** không bao giờ nhấn nhầm *"Gỡ cài đặt" (Uninstall)* hay *"Xóa dữ liệu" (Clear Data)*.
   - **`safety.rs`**: Chống command injection và tự động khóa bảo vệ các gói hệ thống sống còn (SystemUI, Cuộc gọi/Telecom, Đồng hồ báo thức, Bàn phím, Launcher mặc định, Shizuku).
   - **`scorer.rs`**: Chấm điểm mức độ hao pin chạy ngầm (0–100) kết hợp cờ `ApplicationInfo.FLAG_STOPPED` và thời gian nhàn rỗi từ `UsageStatsManager`.
   - **Tương thích Android 15+ (16KB Page Size)**: Cấu hình sẵn cờ liên kết `-Wl,-z,max-page-size=16384` cho mọi kiến trúc (`arm64-v8a`, `armeabi-v7a`, `x86_64`).

3. **Trải nghiệm hiện đại vượt Greenify truyền thống**:
   - Giao diện **Jetpack Compose Material 3** tông màu *Frost Mint & Obsidian Pine* mượt 120 FPS (có bộ đệm biểu tượng `LruCache`).
   - **Ô Cài đặt nhanh (Quick Settings Tile — "Ngủ đông nhanh")** trên thanh trạng thái và **App Shortcut** khi nhấn giữ biểu tượng ứng dụng.
   - **Tự động ngủ đông khi tắt màn hình** có độ trễ thông minh và tự kiểm tra `AudioManager.isMusicActive` để **không bao giờ tắt nhầm ứng dụng nghe nhạc** (Spotify, YouTube Music...) khi khóa màn hình.
   - Tích hợp sẵn hướng dẫn mở khóa **"Cho phép cài đặt bị hạn chế" (Restricted Settings)** cho Android 13/14/15+ ngay trong ứng dụng.

---

## 🗂️ Cấu trúc thư mục

```text
frostify/
├── rust-core/                         # Nhân Rust biên dịch sang libfrostify_core.so qua JNI
│   ├── .cargo/config.toml             # Căn chỉnh trang nhớ 16KB chuẩn Android 15+
│   ├── Cargo.toml
│   └── src/
│       ├── lib.rs                     # Điểm xuất hàm JNI sang Kotlin RustBridge
│       ├── meminfo.rs                 # Bộ phân tích /proc/meminfo
│       ├── accessibility_fsm.rs       # FSM nhận diện nút Buộc dừng đa hãng & chốt chặn an toàn
│       ├── root_script.rs             # Bộ sinh kịch bản POSIX Root & Ngủ đông sâu AppOps chống chèn lệnh
│       ├── safety.rs                  # Kiểm duyệt cú pháp gói & bảo vệ lõi (kể cả Magisk/KernelSU/APatch)
│       └── scorer.rs                  # Thuật toán chấm điểm ưu tiên ngủ đông (0..100)
├── app/
│   ├── build.gradle.kts               # Tích hợp tự động task Gradle `buildRustJniLibs`
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── aidl/.../IShizukuForceStopService.aidl
│       └── java/vn/dormant/app/
│           ├── MainActivity.kt
│           ├── FrostifyApp.kt
│           ├── nativebridge/RustBridge.kt
│           ├── data/                  # AppScanner (FLAG_STOPPED + UsageStats) & DataStore
│           ├── root/                  # RootController (Magisk / KernelSU / APatch uid=0 & Deep Freeze)
│           ├── shizuku/               # ShizukuController & ShizukuForceStopService
│           ├── service/               # FrostifyAccessibilityService, TileService, ScreenOffManager
│           └── ui/                    # Jetpack Compose Material 3 UI, Theme & ViewModel
├── scripts/build-rust.sh              # Script kiểm thử & biên dịch nhanh thư viện JNI
└── .github/workflows/build-apk.yml    # CI tự động build Rust + xuất file APK trên GitHub Actions
```

---

## 🛠️ Hướng dẫn biên dịch (Build)

### Cách 1: Biên dịch trên máy cá nhân (Android Studio + Rust NDK)

1. **Cài đặt Rust & `cargo-ndk`**:
   ```bash
   curl --proto '=https' --tlsv1.2 -sSf https://sh.rustup.rs | sh
   ./scripts/build-rust.sh
   ```
   *(Lưu ý: Đảm bảo bạn đã cài **Android NDK** trong Android Studio -> SDK Manager -> SDK Tools -> NDK Side by side và đặt biến môi trường `ANDROID_NDK_HOME`).*

2. **Mở bằng Android Studio** (Ladybug / Meerkat trở lên):
   - Mở thư mục `frostify`.
   - Nhấn **Run ▶** (Gradle task `buildRustJniLibs` sẽ tự động biên dịch `rust-core` vào `app/src/main/jniLibs` trước khi đóng gói APK).

### Cách 2: Biên dịch tự động trên đám mây (GitHub Actions — Không cần cài SDK/NDK)

- Đẩy mã nguồn lên một kho chứa GitHub; workflow `.github/workflows/build-apk.yml` sẽ tự động chạy `cargo test`, biên dịch `libfrostify_core.so` cho 3 kiến trúc CPU và xuất sẵn tệp **`Frostify-debug-apk`** trong mục **Actions -> Artifacts**.

---

## 📱 Mẹo cấp quyền trên Android 13 / 14 / 15+

- **Với Trợ lý Trợ năng (khi cài từ file APK bên ngoài Play Store)**:
  Android 13+ mặc định bật bảo vệ *Cài đặt bị hạn chế (Restricted Settings)*. Trong Frostify:
  1. Chạm vào viên thuốc trạng thái động cơ trên thẻ chính -> nhấn **"Mở khóa hạn chế"** (hoặc vào *Cài đặt -> Ứng dụng -> Frostify*).
  2. Nhấn biểu tượng menu **`⋮`** ở góc trên bên phải -> chọn **"Cho phép cài đặt bị hạn chế"**.
  3. Quay lại bật **Frostify • Trợ lý Ngủ đông** trong Cài đặt Trợ năng.
- **Với Shizuku (Tùy chọn không cần Root)**:
  Khởi động dịch vụ Shizuku qua *Gỡ lỗi không dây (Wireless Debugging)* ngay trên điện thoại (Android 11+), sau đó chọn chế độ **Shizuku Tăng tốc** hoặc **Tự động Thông minh** trong Frostify và nhấn **Cấp quyền**.
- **Với máy đã Root (Magisk / KernelSU / APatch)**:
  - **Magisk**: Chọn **Quyền Root Cao Nhất** -> nhấn **"Yêu cầu quyền Root"** và bấm *Cho phép (Grant)* trên hộp thoại Magisk.
  - **KernelSU / APatch**: Vì KernelSU và APatch ẩn nhị phân `su` ở tầng nhân Linux đối với ứng dụng chưa được cấp quyền, hãy nhấn nút **"Mở KernelSU / APatch"** ngay trong Frostify -> bật công tắc Superuser cho **Frostify** -> quay lại nhấn **"Yêu cầu quyền Root"**.
