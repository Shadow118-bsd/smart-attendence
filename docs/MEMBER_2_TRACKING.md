# MEMBER 2 — DETAILED CODE, ARCHITECTURE & PROGRESS TRACKING (SmartAttendance v2)

> **Owner:** Member 2 (Thanh Khôi) — Backend Core Platform, Multi-Tenant, Scheduling, Approvals, Audit & Android Admin Hub  
> **Branch:** `Khoi` (đã đồng bộ với `origin/Develop` @ `1d1f99e` và merge `origin/Phuc` @ `17c5633`)  
> **Status:** ✅ Hoàn thiện toàn bộ nền tảng M2 + **Chuỗi Cà Phê (`CAFE` / `V9`)**, 6-Role RBAC + Maker-Checker, Biểu đồ Doanh thu, Làm lương 3 bước, **Xem giờ công nhân sự (Toàn chuỗi / Từng chi nhánh / Từng nhân sự)** trên Android Studio (`mobile/features/admin/`)  
> **Last Updated:** 2026-12-16

---

## 1. Tổng Quan & Phạm Vi Đã Hoàn Thành

Thành viên 2 chịu trách nhiệm toàn bộ nền tảng lõi Backend, cô lập đa tổ chức (`Multi-Tenant`), phân quyền (`RBAC` + `Branch ABAC`), lịch làm việc, quy trình đơn từ/phê duyệt, kiểm toán bất biến, lớp tích hợp M2 ↔ M3, giao diện `web-admin/` và bộ màn hình quản trị tương ứng trên Android Studio (`mobile/.../features/admin/`) để có thể vận hành và chấm điểm trực tiếp trên cả **Web Admin** lẫn **Android App**.

| Thành phần | Trạng thái | Mô tả ngắn gọn |
|---|---|---|
| **Backend Core (`shared/`)** | ✅ Done | JWT HS256 (pure Java 17), `SecurityConfig` Deny-by-Default, `RequestIdFilter`, `GlobalExceptionHandler` (scoped M2 + `integration`), `ApiEnvelope`, `ClockConfig` |
| **5 Domain Modules (`modules/`)** | ✅ Done | `identity_tenant`, `scheduling`, `requests_approvals`, `audit_notifications`, **`cafe_revenue`** (tuân thủ Inward DIP & 9 rule ArchUnit) |
| **PostgreSQL Schema (`V8` & `V9`)** | ✅ Done | `V8__module2_platform_schema.sql` + **`V9__cafe_chain_operations.sql`** (`branch_invites`, `member_join_logs`, `branch_daily_revenues`, `revenue_change_logs` bất biến bằng DB trigger, `revenue_edit_requests`, `work_shifts.split_group_id`, `users.branch_locked/join_status/hourly_rate/job_title`, `branches.closing_time`) |
| **Tích hợp M2 ↔ M3 (`integration/`)** | ✅ Done | Nối đủ `BiometricPlatformPort`, `AttendanceContextPort` (+ báo thiếu check-out tăng cấp 1 bậc `NV -> QL -> Chủ`), `AttendanceCorrectionWorkflow`, `PayrollAccess`, `PayrollContextPort`, `PayrollQueryPort.locked`, `ManagerLivePresenceController`, `PayrollReportController` (+ `GET /api/v1/payroll/policies`), **`WorkHoursAnalyticsController`** (`GET /api/v1/analytics/work-hours/summary` & `/employees/{id}`) |
| **Web Admin (`web-admin/`)** | 🗑️ Removed | Đã gỡ bỏ đồng bộ theo nhánh `origin/Phuc` (`17c5633`) vì môn học chấm trực tiếp trên **Android Studio**; toàn bộ tính năng quản trị đã có đầy đủ trên Android App |
| **Android Admin (`mobile/features/admin/`)** | ✅ Done | Đưa toàn bộ Dashboard theo Role (Doanh thu, Labor Cost %, Chi tiết chi nhánh `Họ tên - Chức danh`, biểu đồ Canvas native), `AdminRevenueActivity` (Ngày/Tuần/Quý + lịch), **`AdminWorkHoursActivity`** (Biểu đồ giờ công toàn chuỗi / từng chi nhánh / từng nhân sự theo Ngày & Tuần + lịch), `AdminPayrollActivity` (3 bước + `LOCKED → PAID`), `JoinByInviteActivity`, Mã mời 1h, Ca gãy 2 khung giờ & 6 phân hệ quản trị xuống Android (0 thư viện ngoài thêm mới) |

---

## 2. Phân Quyền Chi Tiết 6 Vai Trò (`RBAC` + `Multi-Tenant` + `Branch ABAC`)

Mọi truy vấn đều lọc cứng theo `tenant_id` trích từ JWT (cấm tin `tenant_id` từ client body) và khóa ở tầng PostgreSQL. Quyền trên Backend (`IdentityAccessPolicy`, `HrRequestDecisionPolicy`, `PayrollAccess`) và UI (`Web Admin` + `AdminAccessPolicy` trên Android) đồng nhất theo ma trận sau:

| Vai trò | Phạm vi dữ liệu | Quyền đã triển khai (Backend + Web Admin + Android) | Giới hạn / Chặn bảo mật |
|---|---|---|---|
| **`OWNER`** *(Chủ hệ thống)* / **`ADMIN`** *(Quản trị)* | Toàn tổ chức (`tenant_id`) | • Khởi tạo tổ chức (`OFFICE` / `CAFE` / `HYBRID`) & đổi mô hình tổ chức.<br>• Tạo/quản lý toàn bộ chi nhánh, cấu hình GPS, bán kính Geofence & Wi-Fi BSSID.<br>• Cấp/sửa/vô hiệu hóa mọi tài khoản (kể cả `OWNER`, `ADMIN`, `HR`, `ACCOUNTANT`, `MANAGER`, `EMPLOYEE`).<br>• Duyệt mở khóa/Reset thiết bị 1:1.<br>• Tạo mẫu ca, xếp lịch phân ca tuần, duyệt/từ chối đơn từ & đổi ca.<br>• Xem **Biểu đồ doanh thu chi tiết (Ngày / Tuần / Quý + chọn khoảng ngày kèm lịch)**, `Labor Cost %`, lịch sử thay đổi và **phê duyệt/từ chối yêu cầu sửa doanh thu đã khóa**.<br>• Gán chính sách lương (`MONTHLY_FIXED` / `HOURLY_SHIFT`), kiểm tra trước (`preview`), chốt khóa sổ kỳ lương & xem báo cáo lương.<br>• Xem Dashboard KPI, biểu đồ, hiện diện live & Nhật ký kiểm toán 6 trường. | • Bị khóa cô lập tuyệt đối theo `tenant_id` (chống IDOR chéo tổ chức).<br>• **Không có quyền nhập, sửa trực tiếp hay chốt khóa doanh thu** (`403 FORBIDDEN` ở Backend + ẩn hoàn toàn trên Android & Web Admin). |
| **`HR`** *(Nhân sự)* | Toàn tổ chức (`tenant_id`) | • Xem Dashboard KPI, biểu đồ, hiện diện live & chi nhánh.<br>• Tạo tài khoản & cập nhật vai trò/chi nhánh/loại hợp đồng cho nhân sự (`EMPLOYEE`, `MANAGER`, `HR`, `ACCOUNTANT`).<br>• Tạo mẫu ca, xếp lịch phân ca tuần cho các chi nhánh.<br>• Phê duyệt/từ chối đơn từ nhân sự (trong Hub / Web Admin).<br>• Kiểm tra trước, chốt kỳ lương & xem báo cáo lương, xem Nhật ký kiểm toán. | • **Bị chặn tạo hoặc nâng quyền lên `OWNER` / `ADMIN`** (`403` + ghi log `USER_ROLE_ESCALATION_DENIED`).<br>• Không được đổi mô hình tổ chức, tạo chi nhánh mới hoặc gán chính sách lương (`PUT /payroll/policies`). |
| **`ACCOUNTANT`** *(Kế toán)* | Toàn tổ chức (`tenant_id`) | • Xem **Biểu đồ doanh thu chi tiết (Ngày / Tuần / Quý + chọn khoảng ngày kèm lịch — chỉ hiển thị số liệu doanh thu, ẩn Labor Cost %)**.<br>• **Nhập/cập nhật doanh thu ngày (`OPEN`), chốt khóa (`LOCKED`) và gửi yêu cầu sửa sau khóa kèm lý do**.<br>• **Làm lương trọn quy trình cho nhân viên:** xem danh sách nhân sự làm lương theo chi nhánh, cập nhật đơn giá giờ/lương tháng (`PUT /users/{id}/pay-rate`), gán chính sách lương M3 (`PUT /payroll/policies/{id}`), kiểm tra trước (`preview`), **Chốt & khóa sổ kỳ lương** (`POST /payroll/runs` với `Idempotency-Key`), xem báo cáo bảng lương & xuất CSV (Web Admin).<br>• Đối soát sửa công thủ công & xem Nhật ký kiểm toán 6 trường. | • Không tự duyệt yêu cầu sửa doanh thu đã khóa (`403`).<br>• Không xem chỉ số `Labor Cost %` trên màn doanh thu.<br>• Không tạo/sửa chi nhánh, không nâng quyền/vô hiệu hóa tài khoản, không xếp ca hay duyệt đơn nghỉ/OT. |
| **`MANAGER`** *(Quản lý chi nhánh)* | Chỉ chi nhánh được gán (`default_branch_id` — Branch ABAC) | • Xem Dashboard KPI, biểu đồ, hiện diện live, lịch sử chấm công & nhân sự **thuộc chi nhánh mình**.<br>• Cấu hình GPS, bán kính & Wi-Fi BSSID cho chi nhánh mình.<br>• Duyệt Reset thiết bị 1:1 cho nhân sự thuộc chi nhánh mình.<br>• Tạo mẫu ca & xếp lịch phân ca tuần cho chi nhánh mình.<br>• Phê duyệt/từ chối đơn nghỉ, OT, giải trình công & đổi ca trong chi nhánh mình.<br>• Kiểm tra trước & chốt kỳ lương trong phạm vi chi nhánh mình; xem Nhật ký kiểm toán. | • **Chặn truy cập chéo chi nhánh (`403 BRANCH_ACCESS_DENIED`)** + ghi Audit Log.<br>• Không tạo chi nhánh, không đổi mô hình tổ chức, không tạo/sửa vai trò tài khoản, không gán chính sách lương. |
| **`EMPLOYEE`** *(Nhân viên Full-time / Part-time)* | Cá nhân (`JWT.sub`) & Thiết bị đã bind | • Đăng nhập Mobile App (tự động Device Binding 1:1 + EC P-256 SPKI), đổi mật khẩu, gửi yêu cầu đổi thiết bị.<br>• Check-in/out 3 yếu tố (M1+M3), Break, Temp-out/in, xem lịch ca cá nhân & lịch tuần, gửi yêu cầu đổi ca (`ShiftSwap`).<br>• Gửi đơn `LEAVE`/`OVERTIME`/`CORRECTION`/`RESIGNATION`, hủy đơn chờ duyệt, xem thông báo cá nhân, xem danh bạ nội bộ.<br>• Xem bảng công & phiếu lương cá nhân (`MONTHLY_FIXED` hoặc `HOURLY_SHIFT`). | • **Bị chặn đăng nhập Web Admin (`403 WEB_ADMIN_FORBIDDEN`)**.<br>• Ẩn toàn bộ khu vực Dashboard & Quản trị trên Android App. |

---

## 3. Chi Tiết Các Chức Năng Đã Triển Khai

### Nhóm 1: Định danh, Đa tổ chức, Chi nhánh & Device Binding (`identity_tenant`)
- **Onboarding đa mô hình (`POST /api/v1/organizations/onboarding`):** Khởi tạo tổ chức (`OFFICE` / `CAFE` / `HYBRID`), chi nhánh đầu tiên và tài khoản `OWNER` đầu tiên trong 1 transaction; trả kèm JWT + Refresh Token.
- **Đổi mô hình & Quản lý chi nhánh (`GET/PUT /organizations/mode`, `GET/POST /branches`, `PUT /branches/{id}/location-wifi`):** Cấu hình tọa độ GPS, bán kính Geofence (kiểm tra biên DB `<= 5000m`), danh sách Wi-Fi BSSID hợp lệ; hỗ trợ đồng thời nhiều chi nhánh thuộc loại `OFFICE` và `CAFE` trong cùng tổ chức `HYBRID`.
- **Xác thực & Bảo mật phiên (`POST /auth/login`, `/auth/refresh`, `/auth/logout`, `/auth/change-password`):**
  - JWT HS256 chứa `sub`, `tenantId`, `role`, `empType`, `branchId`, `jti`.
  - **Refresh Token Rotation & Reuse Detection:** Phát hiện dùng lại refresh token cũ đã thu hồi sẽ lập tức thu hồi toàn bộ phiên đang hoạt động của user và ghi `TOKEN_REUSE_DETECTED` vào `audit_logs`.
- **Device Binding 1:1 (`POST /devices/reset-request`, `POST /devices/{userId}/approve-reset`):**
  - Mỗi tài khoản chỉ có tối đa **1 thiết bị `ACTIVE`** (ép bằng partial unique index `uq_user_devices_one_active_per_user` trong `V8`), lưu khóa công khai `EC P-256 SPKI` phục vụ xác thực chữ ký sinh trắc học M3.
  - Khi đổi điện thoại, nhân viên gửi yêu cầu và `OWNER`/`MANAGER` duyệt reset để thu hồi thiết bị cũ + refresh token cũ.
- **Nhân sự & Danh bạ (`GET/POST /users`, `PUT /users/{id}/access`, `GET /users/me`, `GET /directory/employees`):** Cấp tài khoản, phân vai trò, đổi chi nhánh mặc định, đổi loại hợp đồng (`MONTHLY_FIXED` / `HOURLY_SHIFT`).

### Nhóm 2: Mẫu ca, Xếp lịch phân ca & Đổi ca (`scheduling`)
- **Mẫu ca 6 chế độ (`GET/POST /shifts/templates`):** Hỗ trợ đầy đủ `FIXED`, `ROTATING`, `SPLIT_SHIFT`, `MINI_SHIFT`, `OPEN_SHIFT`, `FLEXTIME`; hỗ trợ ca xuyên qua nửa đêm (`crosses_midnight`), 3 chính sách nghỉ (`NONE`, `FIXED_WINDOW`, `FLEXIBLE_DURATION`), ngưỡng đi muộn/về sớm/ra ngoài và `heartbeat_interval_minutes`.
- **Xếp ca hàng loạt & Chống xung đột (`POST /shifts/roster/bulk`, `GET /branches/{id}/shifts`, `GET /shifts/my-upcoming`, `GET /shifts/weekly`):**
  - Chặn gán 2 ca chồng lấn giờ trên cùng nhân viên (`BR-007` → `409 SHIFT_OVERLAP`), đồng thời vẫn cho phép xếp nhiều ca không trùng giờ trong cùng 1 ngày (ca gãy).
  - Kiểm tra **Clopening Guard** (`min_rest_minutes_between_shifts`, mặc định 480 phút) giữa các ca kế tiếp (`409 CLOPENING_VIOLATION`).
- **Đổi ca (`GET /shifts/{id}/swap-candidates`, `POST /shifts/{id}/swap-requests`):** Tìm đồng nghiệp hợp lệ (không trùng ca & đạt Clopening Guard), tạo `shift_swaps` và phát `ShiftSwapRequestedEvent` sang `requests_approvals` để quản lý duyệt.

### Nhóm 3: Đơn từ, Phê duyệt & Bằng chứng (`requests_approvals`)
- **Quản lý đơn (`POST /requests`, `GET /requests/my`, `POST /requests/{id}/cancel`, `POST /evidence`):** Hỗ trợ 8 loại đơn (`LEAVE`, `OVERTIME`, `SHIFT_SWAP`, `CORRECTION`, `RESIGNATION`, `FACE_REENROLLMENT`, `LATE_CHECKOUT_REVIEW`, `LOCKED_PERIOD_ADJUSTMENT`) kèm kiểm soát sở hữu tệp bằng chứng (`evidence_attachments`).
- **Phê duyệt an toàn đồng thời (`GET /approvals/pending`, `POST /approvals/{id}/decision`):**
  - Dùng Optimistic Locking `@Version` trên `hr_requests` (tranh chấp trả `409 OPTIMISTIC_LOCK_CONFLICT`).
  - Branch ABAC: chỉ `OWNER`/`ADMIN`/`HR` hoặc `MANAGER` cùng chi nhánh mới được duyệt (cấm tự duyệt đơn của chính mình).
  - Tự động kích hoạt tác vụ liên quan trong cùng transaction: duyệt đổi ca → `ShiftSchedulePort.reassignShift`; duyệt tái đăng ký mặt → `BiometricReenrollmentPort`; duyệt giải trình công → `AttendanceCorrectionPort.applyVerifiedInterval`; gửi thông báo kết quả cho nhân viên.

### Nhóm 4: Kiểm toán bất biến & Thông báo (`audit_notifications`)
- **Audit Trail 6 trường (`GET /audit-logs`):** Lưu `actor_id`, `action`, `resource_type/resource_id`, `created_at`, `result`, `context` — tự động ẩn thông tin nhạy cảm (`password`, `token`, `secret`, `embedding`, `biometric`, `publicKey`) và được khóa bằng trigger PostgreSQL `trg_audit_logs_immutable` cấm `UPDATE`/`DELETE`.
- **Thông báo chống trùng (`GET /notifications`, `POST /notifications/read-all`):** Deduplicate theo `dedupe_key` (`idx_notifications_dedupe`) cho thông báo duyệt đơn, cảnh báo quên check-out, cảnh báo rời vùng GPS và phát hành phiếu lương.

### Nhóm 5: Tích hợp M2 ↔ M3 & Báo cáo Lương (`integration/`)
- `M2BiometricPlatformAdapter`: Xác minh thiết bị active + public key EC P-256 + ghi audit sinh trắc học.
- `M2AttendanceContextAdapter` & `M2AttendanceCorrectionWorkflowAdapter`: Cung cấp snapshot ca/chi nhánh/chính sách nghỉ cho M3, xử lý quên check-out & cảnh báo vùng, đồng bộ `PayrollQueryPort.locked(...)` cho `checkoutRequiresReview` và `forwardIfPeriodLocked` / `forwardIntervalIfPeriodLocked` (`TC-010`).
- `M2PayrollAccessAdapter` & `M2PayrollContextAdapter`: Xác thực JWT + RBAC/ABAC + Device Binding cho `PayrollAccess`; tổng hợp chu kỳ tháng (`MONTHLY_FIXED`) & tuần (`HOURLY_SHIFT`), hệ số BLLĐ 2019, audit & thông báo phát hành phiếu lương.
- `ManagerLivePresenceController` (`GET /api/v1/manager/live-presence`) & `PayrollReportController` (`GET /api/v1/payroll/reports`).

### Nhóm 6: Giao diện Quản trị trên Web Admin (`web-admin/`) & Android Studio (`mobile/features/admin/`)
- **Web Admin (Next.js 15 + TS):** Đủ 6 tab + màn Đăng nhập/Onboarding chạy dữ liệu PostgreSQL thật.
- **Android App (Java 17 + XML ViewBinding, 0 thư viện ngoài):**
  - **Điều hướng theo vai trò (`AdminAccessPolicy.isExecutiveDashboardOnly`):** `OWNER` / `ADMIN` đăng nhập hoặc tạo tổ chức xong đi **thẳng vào Dashboard Quản trị (`AdminHubActivity`)** kèm thanh điều hướng đáy `Trang chủ | Danh bạ | Hồ sơ` và chuông Thông báo — bỏ hoàn toàn màn hình ca phân công & Check-in/Check-out cá nhân. Các vai trò đi làm theo ca (`MANAGER`, `HR`, `ACCOUNTANT`, `EMPLOYEE`) vẫn giữ luồng chấm công cá nhân, và `HomeActivity` đã loại bỏ các nút trùng lặp với Dashboard.
  - `OrgOnboardingActivity` & `JoinByInviteActivity` (từ `LoginActivity`): Đăng ký tổ chức mới (kèm tùy chọn `seedDemoData` cho `CAFE`) hoặc nhân viên tự đăng ký vào chi nhánh bằng mã mời 1 giờ.
  - `AdminHubActivity`: Dashboard KPI (bấm trực tiếp từng thẻ KPI để đi tới màn hình chi tiết), thẻ Doanh thu + `Labor Cost %` + cảnh báo chậm chốt, Chi tiết chi nhánh (`Họ tên - Chức danh`), **2 biểu đồ Canvas native** (*Xu hướng giờ công 7 ngày* & *Cơ cấu loại ca Donut*) tải song song qua `ExecutorService` + bộ lọc chi nhánh.
  - `AdminRevenueActivity` + `RevenueBarChartView` (Canvas thuần, 0 thư viện ngoài) + `RevenueChartAggregator`: Biểu đồ cột doanh thu chồng (`Đã chốt khóa` / `Đang mở`) hỗ trợ chế độ **Theo ngày / Theo tuần / Theo quý**, chọn khoảng **Từ ngày – Đến ngày** kèm **icon lịch (`DatePickerDialog`)** ngay bên cạnh, chạm cột xem chi tiết; `OWNER`/`ADMIN` chỉ xem biểu đồ + `Labor Cost %` + lịch sử + duyệt sửa (ẩn hoàn toàn nút nhập/khóa doanh thu); `ACCOUNTANT` xem biểu đồ chi tiết chỉ doanh thu (ẩn `Labor Cost %`) kèm nút `+ Nhập ngày`, `Chốt khóa`, `Xin sửa`.
  - `AdminBranchesActivity`: Đổi mô hình tổ chức, tạo chi nhánh mới (`closingTime`), cấu hình GPS/Wi-Fi.
  - `AdminUsersActivity`: Lọc vai trò, tạo mã mời 1 giờ, duyệt/từ chối gia nhập, hủy liên kết chi nhánh có lý do, tạo/sửa phân quyền + lương giờ (`hourlyRate`) + chức danh (`jobTitle`) (chặn HR tạo `OWNER`/`ADMIN`), duyệt Reset thiết bị 1:1.
  - `AdminRosterActivity`: Tạo mẫu ca 6 loại, xếp ca thường & **xếp Ca Gãy 2 khung giờ tùy chỉnh**, báo lỗi trùng ca `409` tiếng Việt rõ ràng.
  - `AdminPayrollActivity`: Chọn chi nhánh & kỳ tháng, lọc chế độ lương, danh sách nhân sự làm lương kỳ này (kèm nút **`Thiết lập lương`** & **`Chốt lương NV`**), gán chính sách lương + đồng bộ đơn giá giờ (`OWNER`/`ADMIN`/`ACCOUNTANT`), kiểm tra trước (`preview`), chốt & khóa sổ kỳ lương (`Idempotency-Key`), xem báo cáo thực lĩnh.
  - `AdminAuditLogsActivity`: Xem nhật ký kiểm toán 6 trường đã Việt hóa sạch (`REQ-UX-COPY`).

### Nhóm 7: Vận Hành Chuỗi Cà Phê (`CAFE` / `V9`) — Đã Triển Khai Đầy Đủ Full-Stack
- **Onboarding `seedDemoData` (`CAFE`):** Khi bật `seedDemoData = true`, hệ thống tự khởi tạo 2 chi nhánh Cafe (`closing_time`), Kế toán trưởng, Quản lý chi nhánh, 3 nhân sự (`Barista 25.000đ/h`, `Thu ngân 20.000đ/h`, `Phục vụ 20.000đ/h`) và 5 mẫu ca F&B (`Ca Sáng`, `Ca Chiều`, `Ca Tối`, `Ca Đêm +30%`, `Ca Gãy`) qua domain event `CafeDemoSeedRequestedEvent` (không tạo vòng phụ thuộc module).
- **Mã mời chi nhánh 1 giờ & Khóa 1 chi nhánh (`POST /branches/{id}/invites`, `POST /auth/join-by-code`, `POST /branches/join-requests/{id}/decision`, `POST /users/{id}/unlink-branch`):**
  - Mã mời có hạn cứng **60 phút**; chặn đăng nhập khi `PENDING_APPROVAL` (`403 JOIN_PENDING_APPROVAL`); chặn tham gia quán thứ 2 nếu đã `branch_locked = true` (`409 ALREADY_LOCKED_TO_BRANCH` với thông điệp chính xác `"Bạn đã là nhân viên của chi nhánh <tên> rồi."`).
  - Hỗ trợ hủy liên kết chi nhánh kèm lý do bắt buộc + ghi `member_join_logs` & `audit_logs`, cho phép nhân sự chuyển chi nhánh hợp lệ.
  - Hiển thị mức lương giờ chỉ đọc (`hourly_rate`) trên `/users/me` và `ProfileActivity`; hiển thị nhân sự chuẩn **`Họ tên - Chức danh`** tại Chi tiết chi nhánh & Nhân sự.
- **Ca Gãy 2 khung giờ tùy chỉnh (`POST /shifts/roster/split`):** Tạo đồng thời 2 ca làm việc chung `split_group_id` trong 1 transaction, kiểm tra chống trùng giờ & Clopening Guard cho cả 2 khung.
- **Đối soát chéo & Báo quên check-out 1 bậc:**
  - `M2AttendanceContextAdapter.enqueueMissingCheckout`: nhân viên quên check-out → báo Quản lý chi nhánh (fallback Chủ); Quản lý quên check-out → báo thẳng Chủ hệ thống.
  - Duyệt điều chỉnh giờ công thủ công (`CORRECTION` / `LATE_CHECKOUT_REVIEW` / `LOCKED_PERIOD_ADJUSTMENT`) bắt buộc nhập lý do xác nhận, tự động phát cảnh báo `MANUAL_TIME_ADJUSTMENT_ALERT` tới Kế toán & Chủ hệ thống, và đối soát qua `GET /approvals/manual-adjustments`.
- **Module mới `cafe_revenue` (Doanh thu ngày & Labor Cost %):**
  - Nhập/sửa doanh thu `OPEN` (`POST /revenues`), chốt khóa `LOCKED` có Optimistic Locking (`POST /revenues/{id}/lock`).
  - Cố sửa trực tiếp doanh thu đã khóa → trả `409 REVENUE_LOCKED` và **lưu vết `BLOCKED_EDIT_LOCKED`** vào bảng bất biến `revenue_change_logs` (`@Transactional(noRollbackFor = AppException.class)` + trigger PostgreSQL `trg_revenue_change_logs_immutable` cấm `UPDATE`/`DELETE`).
  - Kế toán gửi yêu cầu sửa kèm lý do bắt buộc (`POST /revenues/{id}/edit-requests`) → chỉ `OWNER`/`ADMIN` được phê duyệt (`POST /revenues/edit-requests/{id}/decision`).
  - Cảnh báo chậm chốt khóa (`POST /revenues/check-overdue`): mở ≥ 3 ngày báo `ACCOUNTANT`; mở ≥ 7 ngày báo `OWNER` + `ACCOUNTANT` (chống gửi trùng).
  - Báo cáo tổng hợp `GET /revenues/summary`: tổng doanh thu (Khóa / Mở), quỹ lương nối `PayrollQueryPort`, **Labor Cost %**, cảnh báo chậm chốt và chi tiết từng chi nhánh (`Họ tên - Chức danh`).
- **Tối ưu UX Android:** `OWNER`/`ADMIN` vào thẳng `AdminHubActivity` (không hiển thị ca phân công hay nút check-in/out); ẩn các nút trùng lặp giữa `HomeActivity` và `AdminHubActivity` (gỡ nút `Ghim GPS & Wi-Fi` thừa dưới đáy Dashboard vì đã nằm trong `AdminBranchesActivity`, đổi `Bảng công & Lương` → `Công & Lương của tôi`, đổi ô 4 cho cấp quản lý có Dashboard thành `Giải trình công` cá nhân).

### Nhóm 8: Cập Nhật Mới Nhất (2026-12-16) — Xem Giờ Công Nhân Sự, Làm Lương 3 Bước & Đồng Bộ Nhánh `origin/Phuc`
- **Chức năng mới — Xem giờ công nhân sự trong Tổng quan Kế toán & Nhân sự:**
  - **Backend (`integration/WorkHoursAnalyticsController.java`):** dùng 100% qua `contracts/` (`TenantIdentityPort`, `ShiftSchedulePort`, `AttendancePayrollPort`), không đụng M3, không SQL JOIN chéo module:
    - `GET /api/v1/analytics/work-hours/summary?from=YYYY-MM-DD&to=YYYY-MM-DD&branchId=<tùy chọn>`: tổng hợp giờ thực tế, giờ chuẩn, giờ OT, giờ ca đêm, đi muộn, số ca hoàn tất cho **toàn bộ các chi nhánh** hoặc **lọc 1 chi nhánh riêng lẻ**; trả về `branches` (so sánh chi nhánh), `dailySeries` và danh sách `employees`.
    - `GET /api/v1/analytics/work-hours/employees/{employeeId}?from=...&to=...`: trả về chuỗi ngày `dailySeries` và chi tiết từng ca làm việc thực tế `sessions` của nhân sự được chọn (hỗ trợ Branch ABAC cho `MANAGER`).
  - **Android (`AdminWorkHoursActivity`, `WorkHoursBarChartView`, `WorkHoursChartAggregator`, `activity_admin_work_hours.xml`):**
    - Gắn nút **`Xem giờ công nhân sự`** ngay trong **Tổng quan Kế toán & Nhân sự** (`AdminHubActivity` — `sectionHubAccountantWorkspace`) và Dashboard vận hành (`sectionHubOpsDashboard` cho `OWNER` / `HR` / `MANAGER` / `ADMIN`).
    - **Tab 1 (`Tổng quan chi nhánh`):** chọn **Toàn bộ chi nhánh** hoặc **từng chi nhánh riêng lẻ**; biểu đồ cột stacked Canvas thuần (`Giờ chuẩn` xanh teal + `Tăng ca OT` cam) với 3 chế độ **Theo chi nhánh** (cột `Tổng chuỗi` + từng chi nhánh riêng lẻ), **Theo ngày**, **Theo tuần**; chọn khoảng **Từ ngày – Đến ngày** kèm **icon lịch (`DatePickerDialog`)**; danh sách từng nhân sự với tổng giờ công thực tế hiển thị ngay bên dưới biểu đồ.
    - **Tab 2 (`Chi tiết nhân sự`):** bấm vào bất kỳ nhân sự nào ở Tab 1 sẽ tự chuyển sang Tab 2 hiển thị biểu đồ giờ công riêng của nhân sự đó theo **Theo ngày** / **Theo tuần**, chọn khoảng thời gian **Từ ngày – Đến ngày** kèm **icon lịch (`DatePickerDialog`)** kế bên ô ngày (không cần gõ tay), cùng danh sách chi tiết từng ca làm việc bên dưới.
- **Tối ưu UX Kế toán & Sửa lỗi lưu lại lương `409`:**
  - Đưa 2 nút thao tác chính **`Nhập & Xem doanh thu`** và **`Làm lương nhân viên`** ra thẳng trang chủ Kế toán (`HomeActivity`); gọn hóa `AdminHubActivity` cho Kế toán (`Nhập & Xem doanh thu`, `Làm lương nhân viên`, `Xem giờ công nhân sự` + 2 mục tra cứu hỗ trợ).
  - Thiết kế lại `AdminPayrollActivity` theo quy trình 3 bước rõ ràng (**`1. Cài lương`** → **`2. Kiểm tra`** → **`3. Đã chốt`**), bổ sung `GET /api/v1/payroll/policies` tự tái sử dụng `policyId + version` khi cập nhật lại lương (hết lỗi `409 PAYROLL_CONFLICT`), tích hợp thêm **Lịch sử kỳ chốt lương (`LOCKED → PAID`)** vào Bước 3.
- **Đồng bộ merge từ `origin/Phuc` (`17c5633` & `dc4badf`) — giữ nguyên toàn bộ tính năng nhánh `Khoi`:**
  - Phân tách rõ 6 vai trò: `ADMIN` (IT/Ops — không xử lý doanh thu/lương/duyệt đơn), `OWNER` (Chủ hệ thống — chỉ xem biểu đồ doanh thu + `Labor Cost %` + duyệt sửa sau khóa, **KHÔNG nhập/khóa doanh thu**), `ACCOUNTANT` (duy nhất được nhập/khóa/xin sửa doanh thu, chỉ xem doanh thu ẩn `Labor Cost %`, làm lương 3 bước & xác nhận chi trả `PAID`), `HR` (kiểm tra công `preview`, không tự chốt sổ), `MANAGER` (Branch ABAC nghiêm ngặt — xem chi tiết bên dưới).
  - Tự ẩn phân hệ doanh thu Cafe khi tổ chức ở chế độ `OFFICE` (`canAccessRevenueForOrg`), gỡ thư mục `web-admin/` theo nhánh Phúc (không ảnh hưởng Backend hay Android App).
- **Siết chặt logic phân quyền cho `MANAGER` (Quản lý chi nhánh — Phương án A):**
  - **Cấm nhập doanh thu & khóa xem doanh thu 1 chi nhánh:**
    - Backend (`RevenuePolicy`, `CafeRevenueController`, `CafeRevenueService`): `POST /api/v1/revenues` chỉ cho `ACCOUNTANT` (`MANAGER` gọi trả `403 FORBIDDEN`); `GET /api/v1/revenues/summary` khóa cứng chi nhánh phụ trách của Manager (gọi chi nhánh khác trả `403 BRANCH_ACCESS_DENIED`, ẩn `Labor Cost %`).
    - Android (`AdminAccessPolicy`, `AdminHubActivity`, `AdminRevenueActivity`): đổi tên thẻ thành **"Doanh thu chi nhánh (Chỉ xem)"**, ẩn hoàn toàn nút `+ Nhập ngày`, `Sửa số liệu`, `Chốt khóa`, `Xin sửa`, `Labor Cost %`, tab `Duyệt sửa`, và chỉ hiển thị duy nhất chip chi nhánh phụ trách (ẩn `"Tất cả chi nhánh"` & chi nhánh khác).
  - **Không làm lương cho Kế toán — chỉ xem giờ công & hệ số lương của `EMPLOYEE` thuộc chi nhánh mình:**
    - Backend (`PayrollReportController`, `WorkHoursAnalyticsController`): khi `MANAGER` gọi `GET /payroll/reports`, `GET /payroll/policies`, `GET /analytics/work-hours/summary` chỉ trả về nhân sự có vai trò **`EMPLOYEE` thuộc chi nhánh phụ trách**; gọi `GET /analytics/work-hours/employees/{accountantId}` trả **`403 FORBIDDEN`**.
    - Android (`AdminPayrollActivity`, `activity_admin_payroll.xml`): chuyển giao diện sang chế độ chỉ xem **"Giờ công & Hệ số lương NV"** (`1. Hệ số lương`), lọc cứng chỉ hiển thị `EMPLOYEE` thuộc chi nhánh mình (ẩn hoàn toàn Kế toán, nút cài lương, nút chốt sổ và lịch sử kỳ chốt toàn công ty).
- **Cải thiện thông báo lỗi đăng nhập Android (`AuthRepository.java`):**
  - Sử dụng `AdminApiErrorParser.extractMessage(...)` khi đăng nhập gặp mã lỗi `401`/`403`/`409` để hiển thị chính xác lý do tiếng Việt từ Backend (ví dụ lệch thiết bị `403 DEVICE_MISMATCH`, tài khoản chờ duyệt `403 JOIN_PENDING_APPROVAL`) thay vì báo chung *"Hệ thống đang bận. Vui lòng thử lại sau."*

---

## 4. Kết Quả Kiểm Chứng Đã Chạy Thực Tế

| Hạng mục | Lệnh / Môi trường kiểm chứng | Kết quả |
|---|---|---|
| **Backend (M2 + M3 + `cafe_revenue` + `WorkHoursAnalytics` + RBAC Manager)** | `mvn clean verify` trên PostgreSQL 16.6 thật (`M3_TEST_POSTGRES_URL`, Flyway `V1..V9`, `CafeChainOperationsIntegrationTest` gồm cả step 10 kiểm thử API giờ công & step 11 kiểm thử tiêu cực `MANAGER` bị `403` khi nhập doanh thu / xem doanh thu chi nhánh khác / xem giờ công Kế toán, `Module2AndM3IntegrationTest`, `M3PostgresTest`, toàn bộ M3 Payroll Postgres tests, `BranchInvitePolicyTest`, `RevenuePolicyTest`, 9 `Module2ArchitectureTest`, 6 `ModuleBoundaryArchitectureTest`, unit & `dev-stub`) | **✅ 135 / 135 PASS** (`0` failures, `0` errors, `0` skipped) |
| **Android Studio (`mobile/`)** | `.\gradlew.bat testDebugUnitTest lintDebug assembleDebug --no-daemon` (`AdminModule2MobileTest` gồm unit test `WorkHoursChartAggregator`, `RevenueChartAggregator` & ma trận RBAC 6 vai trò mới) + QA trực tiếp trên Emulator `emulator-5554` cho cả **`ACCOUNTANT`** (7 màn hình giờ công & biểu đồ Ngày/Tuần + `DatePickerDialog`) và **`MANAGER`** (4 màn hình: Dashboard Manager, `Giờ công & Hệ số lương NV` chỉ hiện 2 NV Quận 1 không có Kế toán, `Xem giờ công nhân sự` chỉ hiện CN Quận 1 & 2 NV, `Doanh thu chi nhánh (Chỉ xem)` không có nút nhập & chỉ có chip CN Quận 1) | **✅ Unit Tests, `lintDebug` & `assembleDebug` PASS**, **0 crash** trên Emulator |
| **Kiểm soát phạm vi & bảo mật** | Không thêm thư viện ngoài mới (`pom.xml`, `build.gradle` giữ nguyên); `WorkHoursAnalyticsController` chỉ gọi module `contracts/`; 15/15 rule ArchUnit PASS | **✅ Đúng kiến trúc & phạm vi** |

---

## 5. Tài Liệu & Ghi Chú Phối Hợp Nhóm

1. **Tài liệu kiến trúc:** [ADR-001-module2-auth-jwt-and-integration.md](./04-ARCHITECTURE_DECISION_RECORDS/ADR-001-module2-auth-jwt-and-integration.md)
2. **Handoff bảo mật từ M3 (`docs/M2_BACKEND_SECURITY_HANDOFF.md`):** Còn 46 CVE (Critical/High) trên phiên bản thư viện hiện tại trong `backend/pom.xml` — chờ nhóm chốt nâng phiên bản Spring Boot trước khi mở PR cuối vào `Develop`.
3. **Thư mục `web-admin/`:** Đã được gỡ bỏ đồng bộ theo nhánh `origin/Phuc` (`17c5633`); toàn bộ tính năng quản trị chạy trực tiếp trong ứng dụng Android (`mobile/`) kết nối Backend (`backend/`, cổng `8080`).
