# MEMBER 1 — DETAILED CODE & PROGRESS TRACKING (SmartAttendance v2)

> **Owner:** Member 1 (Android Native Java 17 — `mobile/`)  
> **Status:** Complete (Synced with Live Backend M2 & M3, `dev-stub` Removed) · **Last Updated:** 2026-12-17  
> **Figma UI:** [SmartAttendance — Mobile UI (Phase 1 Core)](https://www.figma.com/design/ZJSXuEmh52Jt6QjyICg0GP/SmartAttendance-%E2%80%94-Mobile-UI--Phase-1-Core-?node-id=5-52&t=OYPe4NZ049jpIbD5-0)  
> **Tham chiếu chuẩn:** [AGENTS.md](../AGENTS.md) | [TEAM_MODULE_SPLIT.md](./TEAM_MODULE_SPLIT.md) | [API_CONTRACTS.md](./API_CONTRACTS.md) | [BUSINESS_MODULES.md](./BUSINESS_MODULES.md)

---

## 1. Phạm Vi & Trách Nhiệm Chi Tiết Của Member 1
Member 1 sở hữu toàn bộ thư mục `mobile/` (Android Studio, Java 17, Clean Architecture + MVVM + Offline-First), phục vụ 2 vai trò trên điện thoại:
* **Nhân viên (Công ty & Quán Cafe):** Đăng ký Face gốc, xem lịch ca (ca hành chính, ca gãy 4h–6h, ca đêm qua 00:00), Check-in/out 3 yếu tố, `Break` (`FLEXIBLE_DURATION`), `TEMP_OUT`/`TEMP_IN`, gửi Giải trình công / Đơn từ, xem Bảng công & Phiếu lương.
* **Quản lý / Chủ quán (RBAC `OWNER`/`MANAGER`):** Ẩn/hiện khu vực quản lý theo Role; nút **"Ghim GPS + Lấy Wi-Fi BSSID Chi nhánh"** đứng ngay tại quán; Duyệt nhanh đơn từ & giải trình công.

---

## 2. Bảng Theo Dõi Triển Khai Theo Từng Package (`mobile/app/src/main/java/com/smartattendance/mobile/`)

| Package | Thành phần / Class dự kiến | Kế thừa từ v1 / Viết mới | Trạng thái | Unit Test / Kiểm chứng |
| :--- | :--- | :---: | :---: | :--- |
| **`core/security/`** | `SecureSessionManager` (`EncryptedSharedPreferences`: JWT, RefreshToken, `deviceId`, `role`, `employmentType`, `branchConfigs`) | Viết mới (nâng cấp từ `SessionManager` v1) | ✅ Done (Slice 1) | `Slice1MobileTest` (RBAC + `HOURLY_SHIFT`) |
| **`core/security/`** | `TokenRefreshAuthenticator` (OkHttp `Authenticator` tự refresh `401` có khóa đồng bộ) & `ApiClient` (`Level.NONE` trên Release) | Viết mới (`EC-03` + `EC-05`) | ✅ Done (Slice 1) | `Slice1MobileTest` (chặn lặp 401) |
| **`core/evidence/`** | `MultiBranchAttendanceVerifier` (Haversine + đa chi nhánh + `emergencyGpsOnlyMode` khi đổi router + chặn Fake GPS & Liveness) | **Port & nâng cấp từ v1** | ✅ Done | `Slice2MobileTest` + `assembleDebug` |
| **`core/evidence/`** | `LocationAntiSpoofService` (Fake GPS 4 tầng + Teleportation), `WifiBssidService`, `FaceBiometricService` (MLKit Pose `<= 30°`, Eye Liveness, `FACE_POSE_INVALID`, Zero-Trash) | **Port & nâng cấp từ v1** | ✅ Done | `assembleDebug` xanh |
| **`core/local/`** | Room DB `SmartAttendanceDb`: `WorkShiftEntity` (lịch ca offline), `AttendanceRecordEntity`, `PendingEventEntity` (có `clientSessionId`, `status`, `retryCount`, `countFailedDeadLetterEvents`) | Nâng cấp từ v1 (+ `work_shifts`) | ✅ Done | Biên dịch Room annotation processor xanh |
| **`core/sync/`** | `OfflineSyncPolicy` (FIFO barrier sau `CHECK_IN`, `MAX_RETRIES = 5`), `SyncWorker` (Dead-Letter notification) & `NetworkChangeReceiver` | **Port & nâng cấp từ v1** | ✅ Done | `Slice2MobileTest` + `assembleDebug` |
| **`core/monitoring/`** | `AttendanceMonitoringService` (Heartbeat bật/tắt theo `shift.heartbeatEnabled`, tạm dừng khi `OnBreak`, dừng khi `404/409`, `PARTIAL_WAKE_LOCK` 10s, **mã hóa offline bằng `QueueCipher.seal` + `queueOwner`**) | **Port & nâng cấp từ v1** | ✅ Done | `assembleDebug` + `lintDebug` xanh |
| **`features/auth/`** | `AuthRepository` (gọi `Slice1Api`, trích đúng `error.code` & `error.message` qua `AdminApiErrorParser`) & `LoginActivity` (hộp thoại hướng dẫn khi `403 DEVICE_MISMATCH`) | Viết mới (theo v2 contract) | ✅ Done | `Slice1MobileTest` + `Member1LiveIntegrationTest` |
| **`features/shifts/`** | `ShiftStateResolver`, `HomeActivity`, `WeeklyShiftScheduleActivity` (`WeeklyCalendarHelper` lịch tuần động không hardcode tháng 12) & `ShiftSwapActivity` (vị trí ca động, bỏ fallback `"w-4"`) | Nâng cấp từ v1 | ✅ Done | `Slice2MobileTest` + `Member1LiveIntegrationTest` |
| **`features/attendance/`** | `AttendanceRepository`, `FaceVerificationActivity` (SFace ONNX + EC P-256 + `CheckInWindow` 15p) & `AttendanceCorrectionActivity` (**đăng ký ảnh `/evidence`, `additionalEvidenceIds`, `lateSubmissionReason` 48h, xem & `supplement`**) | Nâng cấp + Viết mới | ✅ Done | `Slice3MobileTest` + `Member1LiveIntegrationTest` |
| **`features/requests/`** | `RequestApprovalRepository`, `RequestMenuActivity` (`RequestDateRangeParser` + `DatePickerDialog` + quỹ phép thật từ `GET /users/me`) & `RequestHistoryActivity` | Nâng cấp từ v1 | ✅ Done | `Member1LiveIntegrationTest` + `assembleDebug` |
| **`features/payroll/`** | `PayrollRepository`, `PayrollDisplayFormatter`, `MonthlyTimesheetActivity` & `PayslipActivity` (2 chế độ Công ty/Cafe + **xuất file PDF thật bằng `PdfDocument`**) | Nâng cấp từ v1 | ✅ Done | `Slice3MobileTest` + `assembleDebug` |
| **`features/manager/`** | `BranchLocationRepository`, `BranchLocationSetupActivity` (chọn chi nhánh thật từ `GET /branches`, bỏ fallback stub), `ApprovalListActivity` & `ApprovalDetailActivity` | Viết mới + Nâng cấp | ✅ Done | `Slice1MobileTest` + `assembleDebug` |
| **`features/profile/`** | `ProfileActivity`, `PersonalProfileDetailActivity` & `SettingsSecurityActivity` (đổi mật khẩu + **gửi yêu cầu mở khóa/đổi thiết bị `POST /devices/reset-request`**) | Viết mới | ✅ Done | `assembleDebug` + `lintDebug` xanh |

---

## 3. Checklist Tích Hợp Member 1 ↔ Member 2 & Member 3
* [x] **M1 ↔ M2 (`Slice 1`):** Chốt JSON `POST /api/v1/auth/login` trả kèm `assignedBranches[]` (GPS + BSSID), `POST /api/v1/auth/refresh` và luồng `POST /api/v1/devices/reset-request` + bắt mã `403 DEVICE_MISMATCH`.
* [x] **M1 ↔ M2 (`Slice 1`):** Nối nút Quản lý **"Ghim GPS + Lấy Wi-Fi BSSID"** chọn chi nhánh thật từ `GET /api/v1/branches` gọi `PUT /api/v1/branches/{branchId}/location-wifi` (bỏ toàn bộ fallback stub).
* [x] **M1 ↔ M3 (`Slice 1`):** Nối `GET /api/v1/biometrics/status` & `POST /api/v1/biometrics/enroll` (SFace ONNX 128-d + EC P-256).
* [x] **M1 ↔ M3 (`Slice 2`):** Nối `POST /api/v1/attendance/check-in` có `clientSessionId` + `eventId` + `CheckInWindow` 15 phút & `QueueCipher` mã hóa cả `HEARTBEAT` offline.
* [x] **M1 ↔ M3 (`Slice 2`):** Nối `POST /api/v1/attendance/break/start-end` & `temp-out`/`temp-in` đảm bảo Heartbeat không phạt `OUT_OF_BOUNDS` oan.
* [x] **M1 ↔ M2/M3 (`Slice 3`):** Nối đầy đủ `POST /api/v1/evidence`, `POST /api/v1/attendance/corrections` (`CorrectionSubmissionDto`, `additionalEvidenceIds`, `lateSubmissionReason` 48h), `GET/POST .../corrections/{id}/supplement`, `GET /api/v1/attendance/violations` (nullable), `POST /api/v1/requests` (ngày thật) và `GET /api/v1/payroll/my-payslip-details` (+ xuất PDF thật). *(Đã xóa hẳn gói backend giả lập `com.smartattendance.stub`.)*

---

## 4. Nhật Ký Thay Đổi Code Của Member 1 (Change Log)

| Ngày | Slice / Phiên bản | Tóm tắt thay đổi | Bằng chứng kiểm chứng (`gradlew`) |
| :--- | :--- | :--- | :--- |
| **03/12/2026** | **v2.0.0-init** | Khởi tạo khung Clean Architecture `mobile/` + lập kế hoạch port thuật toán lõi từ v1 (`AttendanceVerifier`, Fake GPS 4 tầng, `SyncWorker` FIFO, `ShiftStateResolver`). | Khung khởi tạo |
| **03/12/2026** | **v2.1.0-slice1** | Code hoàn chỉnh **Slice 1** cho Member 1 (`SecureSessionManager` dùng `EncryptedSharedPreferences`, `TokenRefreshAuthenticator`, `ApiClient` tắt log Release, `Slice1Api`, `AuthRepository`, `BranchLocationRepository`) + **Backend mẫu (`dev-stub`) để test chung** *(lưu ý thay bằng code thật của M2/M3 khi ghép)*. | `mvn test` (3/3) & `gradlew testDebugUnitTest` (4/4) |
| **03/12/2026** | **v2.2.0-slice2** | Code hoàn chỉnh **Slice 2** cho Member 1 (`Slice2Api`, `MultiBranchAttendanceVerifier` có `emergencyGpsOnlyMode`, Room DB 3 bảng `work_shifts`/`attendance_records`/`pending_events`, `OfflineSyncPolicy` FIFO, `ShiftStateResolver` ca gãy/ca đêm/`ON_BREAK`/Dead-Letter) + **Backend mẫu Slice 2 (`Slice2StubController`)** *(lưu ý thay bằng code thật của M2/M3 khi ghép)*. | `mvn test` (4/4) & `gradlew testDebugUnitTest` (9/9) |
| **03/12/2026** | **v2.3.0-slice3** | Code hoàn chỉnh **Slice 3** cho Member 1 (`Slice3Api`, `AttendanceCorrectionRepository`, `RequestApprovalRepository` hỗ trợ RBAC + Optimistic Lock `409`, `PayrollRepository` & `PayrollDisplayFormatter` 2 chế độ Công ty/Cafe) + **Backend mẫu Slice 3 (`Slice3StubController`)** *(lưu ý thay bằng code thật của M2/M3 khi ghép)*. | `mvn test` (5/5) & `gradlew testDebugUnitTest` (13/13) |
| **03/12/2026** | **v2.4.0-m1-complete** | Hoàn thiện toàn bộ tầng Services phần cứng (`LocationAntiSpoofService` 4 tầng, `WifiBssidService`, `FaceBiometricService` MLKit, `AttendanceRepository`, `SyncWorker` + `NetworkChangeReceiver`, `AttendanceMonitoringService`) và **8 màn hình XML + Activity** hoàn chỉnh cho Member 1 (`mobile/`), đồng thời thêm `web-admin/Dockerfile` vào Docker Compose. | `gradlew assembleDebug testDebugUnitTest` & `docker compose config -q` |
| **03/12/2026** | **v2.5.0-figma-ux** | Đồng bộ giao diện `mobile/` khớp với Figma **01–07 + 09** (Zinc + Teal drawables, ShiftSelectorStrip, FaceGuideOval, BottomSheet Vé điện tử & Diagnostic Zero-Trash, Break & Temp-Out, In-Out History & Sync), áp chuẩn **`REQ-UX-COPY`** xóa sạch enum/HTTP khỏi UI, và nâng cấp `project-bootstrapper/SKILL.md` thêm Bước 5 (UI & Figma). | `gradlew assembleDebug testDebugUnitTest` |
| **17/12/2026** | **v2.6.0-live-integration** | Chuẩn hóa toàn bộ Retrofit contracts (`Slice1Api`, `Slice3Api`, `MobileExtendedApi`) khớp 1:1 Backend thật M2 & M3; xóa hẳn gói backend giả lập `com.smartattendance.stub` + `application-dev-stub.yml`; thay toàn bộ dữ liệu stub/hardcode trong Java & XML (`RequestMenuActivity`, `AttendanceCorrectionActivity`, `WeeklyShiftScheduleActivity`, `ShiftSwapActivity`, `BranchLocationSetupActivity`, `ApprovalDetailActivity`, `PayslipActivity` xuất PDF thật); mã hóa `HEARTBEAT` offline qua `QueueCipher.seal` + `queueOwner`; thêm luồng `POST /devices/reset-request` & hộp thoại `DEVICE_MISMATCH`. | `mvn clean test` (153 tests, 0 fail, 52 skipped không chạy Docker, ArchUnit 15/15 xanh) & `gradlew testDebugUnitTest assembleDebug lintDebug` (65/65 pass, BUILD SUCCESSFUL) |
