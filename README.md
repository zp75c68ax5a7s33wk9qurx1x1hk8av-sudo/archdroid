# Arch Linux ARM Desktop Launcher (Android APK)

Ứng dụng Android giao diện **Arch Linux ARM** (hỗ trợ chuyển đổi giữa **XFCE4** và **Hyprland**) hoạt động như **Màn hình chính (Home Launcher)** và ẩn khỏi App Drawer thông thường.

## Tính năng chính
- **Tên & Logo**: `Arch Linux` với icon & watermark chuẩn Arch Linux ARM.
- **Ẩn khỏi App Drawer & Đặt làm Màn hình chính**: Chỉ khai báo `CATEGORY_HOME` + `CATEGORY_DEFAULT` (không có `CATEGORY_LAUNCHER`). Sau khi cài APK, vào **Cài đặt → Ứng dụng → Ứng dụng mặc định → Màn hình chính → Arch Linux** để mở.
- **Đầy đủ quyền Android**: Khai báo đầy đủ quyền trong `AndroidManifest.xml` kèm trung tâm cấp quyền 1 chạm trong **Arch Settings**.
- **Giao diện đa cửa sổ XFCE4 + Hyprland**: Thanh panel/Waybar, Whisker Menu, 4 Virtual Workspaces, kéo thả/phóng to/thu nhỏ/thu gọn cửa sổ, đổi theme & wallpaper trực tiếp.
- **Terminal (`zsh`)**: `fastfetch` / `neofetch` (thông số phần cứng & mạng thật), gõ `<tên ứng dụng>` hoặc `open <tên>` để mở bất kỳ app Android nào đã cài, `thunar`, `htop`, `firefox`, `wifi`, `mousepad`, `pacman`, `ls/cd/cat/mkdir/rm/cp/mv/df/free`, `ip/ping/curl/dns`, `sh <cmd>`.
- **Thunar File Manager hoạt động thật**: Duyệt `/storage/emulated/0`, tạo thư mục/tệp, sao chép, di chuyển, đổi tên, xóa, mở tệp bằng Android hoặc chỉnh sửa bằng Mousepad.
- **htop System Monitor**: Theo dõi CPU từng nhân, RAM, tải hệ thống, pin và danh sách ứng dụng/thread theo thời gian thực.
- **Firefox Browser thật**: Trình duyệt `WebView` đa tab, thanh URL/tìm kiếm, bookmarks, chế độ Desktop UA, tải tệp qua Android `DownloadManager`.
- **Ghép nối Wi-Fi**: Quét mạng Wi-Fi xung quanh, xem IP/tốc độ/tín hiệu, nhập mật khẩu kết nối trực tiếp hoặc mở nhanh bảng Wi-Fi Android.

## Cách build APK tự động bằng GitHub Actions
1. Tạo repository mới trên GitHub và đẩy toàn bộ thư mục dự án lên nhánh `main` (hoặc tạo tag `v1.0.0`).
2. Vào tab **Actions** trên GitHub → workflow **Build Arch Linux ARM APK** sẽ tự động chạy và build ra:
   - `ArchLinux-ARM-debug.apk`
   - `ArchLinux-ARM-release.apk` (đã ký sẵn bằng keystore tạo trong CI)
3. Tải file `.apk` trong mục **Artifacts** của workflow (hoặc mục **Releases** nếu đẩy tag `v*`) về điện thoại và cài đặt.
