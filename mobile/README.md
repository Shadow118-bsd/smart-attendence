# Mobile App — SmartAttendance v2 (Android Native Java 17)

Ứng dụng di động dành cho **Nhân viên** (100% thao tác chấm công, lịch ca, giải trình, phiếu lương) và **Quản lý / Chủ quán** (duyệt nhanh & ghim GPS + Wi-Fi BSSID tại chi nhánh). Mở trực tiếp bằng **Android Studio**.

## Kiến Trúc Clean Architecture & Offline-First
* `core/security/` — `EncryptedSharedPreferences` (JWT + Refresh Token + `deviceId`), OkHttp `Authenticator` tự refresh `401`, tắt log `BODY` trên bản Release (`Level.NONE`).
* `core/local/` — Room DB gồm 3 bảng chuẩn: `work_shifts` (cache lịch ca offline), `attendance_records`, `pending_events` (FIFO barrier + `clientSessionId` + cảnh báo Dead-Letter UI).
* `core/evidence/` — Tái sử dụng & nâng cấp từ v1: Haversine Distance, Fake GPS 4 tầng (Teleportation Check), Wi-Fi BSSID đa chi nhánh, CameraX thu hình liên tục, ML Kit kiểm tra khuôn mặt và góc, SFace tạo vector 128 chiều khi offline. Bằng chứng được ký trên thiết bị để M3 xác minh.
* `features/shifts/` — Hiển thị danh sách ca được phân công hôm nay (`WorkShift`), hỗ trợ **nhiều ca gãy/ngày** và **ca đêm qua 00:00**.
* `features/attendance/` — Check-in/out 1-chạm, `Break` (`FLEXIBLE_DURATION`), `TEMP_OUT`/`TEMP_IN`, Heartbeat theo cấu hình ca, Giải trình công (`AttendanceCorrection`).
* `features/manager/` — Chỉ hiện với Role `OWNER`/`MANAGER`: Duyệt đơn nhanh & Nút **"Ghim GPS + Lấy Wi-Fi BSSID Chi nhánh"**.
