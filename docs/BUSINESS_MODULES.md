# BUSINESS MODULES SPECIFICATION — SmartAttendance v2 (Greenfield BRD)

> **Version:** 1.0.0 (Greenfield) · **Status:** Active Specification  
> **Scope:** Full System — Backend (Spring Boot Modular Monolith) + Web Admin (React/Next.js TS) + Mobile App (Android Native Java)  
> **Traceability:** Mọi mã `FR-xxx`, `BR-xxx`, `TC-xxx` truy xuất 2 chiều sang mã nguồn và bài test (`docs/rules/00-CORE_PRINCIPLES.md §33`).

---

## 1. Project Overview (Tổng Quan & Phạm Vi)
* **Tên sản phẩm:** SmartAttendance v2 — Nền tảng Chấm công Thông minh & Quản lý Ca làm việc Đa Chi Nhánh.
* **Tệp khách hàng mục tiêu (3 Trục Cấu Hình Độc Lập — Multi-Tenant Unified Core):**
  1. **Trục 1 — Mô hình Tổ chức / Địa điểm (`org_type`: `OFFICE` | `CAFE` | `HYBRID`):**
     * **`OFFICE` (Doanh nghiệp / Văn phòng):** Mặc định bật mẫu Ca cố định / Giờ linh hoạt (`08:00–17:30`, nghỉ trưa `FIXED_WINDOW`), trọng tâm đơn Nghỉ phép / OT / Thôi việc. Vẫn hỗ trợ Part-time/Thực tập sinh tính lương giờ nếu phát sinh.
     * **`CAFE` (Quán Cafe & Chuỗi F&B 1–10 chi nhánh):** Hỗ trợ đầy đủ cả **nhân viên Full-time** (Cửa hàng trưởng, Thu ngân, Pha chế chính làm 8h cố định/xoay ca hưởng lương tháng) lẫn **nhân viên Part-time** (ca gãy `SPLIT_SHIFT`, ca ngắn 4h–6h `MINI_SHIFT`, ca mở `OPEN_SHIFT`, ca đêm `+30%`), nghỉ linh hoạt (`FLEXIBLE_DURATION`) và Đổi ca.
     * **`HYBRID` (Doanh nghiệp kết hợp Khối Văn phòng + Chuỗi Cửa hàng):** Quản lý đồng thời nhiều loại chi nhánh (`Văn phòng HQ` vs `Quán Cafe`) trong cùng 1 tenant nhưng cô lập lịch ca, chính sách lương và bộ lọc theo chi nhánh/nhân viên.
  2. **Trục 2 — 6 Mô hình Ca Làm Việc (`shift_pattern` trên `ShiftTemplate`):** Hỗ trợ đầy đủ `FIXED` (Ca cố định/hành chính), `ROTATING` (Ca xoay Sáng/Chiều/Đêm), `SPLIT_SHIFT` (Ca gãy 2 phân đoạn tách rời giữa ngày), `MINI_SHIFT` (Ca ngắn tự chọn 4h–6h), `OPEN_SHIFT` (Ca mở tự bấm nhận ca trống), và `FLEXTIME` (Giờ linh hoạt đủ tổng giờ ngày) — kèm `BreakPolicy` (`NONE` / `FIXED_WINDOW` / `FLEXIBLE_DURATION`), `crosses_midnight`, chống trùng ca và khoảng nghỉ tối thiểu giữa 2 ca (`Clopening Guard`).
  3. **Trục 3 — Chính sách Tính Công & Lương từng Nhân viên (`employment_type` & `PayPolicy` độc lập khỏi `OFFICE`/`CAFE`):**
     * **`MONTHLY_FIXED` (Lương tháng cố định — Full-time):** Dùng cho cả nhân viên Văn phòng lẫn Cửa hàng trưởng/Pha chế Full-time Quán Cafe.
     * **`HOURLY_SHIFT` (Lương theo giờ hoặc khoán ca — Part-time / Xoay ca):** Tính theo phút thực tế `ACTUAL_MINUTES` (hoặc làm tròn 15p đối xứng công bằng / khoán theo ca `PER_SHIFT_FLAT`), tuân thủ hệ số Bộ luật Lao động 2019 (ca đêm `+30%`, OT thường `150%`, nghỉ tuần `200%`, Lễ/Tết `300%`, OT đêm Lễ/Tết `390%`).
* **Phạm vi In-Scope (v2.0):**
  * **Multi-Tenant & Multi-Branch Onboarding:** Chủ quán/HR tạo tổ chức, tạo nhiều chi nhánh, đứng tại chi nhánh bấm nút **"Ghim GPS + Lấy Wi-Fi BSSID"** trên app, mời nhân viên.
  * **Biometric Enrollment & 3-Factor Check-In:** Đăng ký khuôn mặt gốc (Face Enrollment) → So khớp 1:1 + Liveness/Pose + GPS 4-tier Anti-Spoofing + Wi-Fi BSSID Chi nhánh + **Device Binding**.
  * **Shift Scheduling & Roster:** `ShiftTemplate` + `BreakPolicy` (`NONE`/`FIXED_WINDOW`/`FLEXIBLE_DURATION`) + xếp lịch tuần trên Web Admin + Đổi ca (`ShiftSwap`) + Hỗ trợ ca gãy & ca đêm qua 00:00.
  * **Attendance & Corrections:** Check-in/out 1-chạm, Break, `TEMP_OUT`/`TEMP_IN`, Heartbeat/Geofence (cấu hình bật/tắt theo ca để tiết kiệm pin), **Giải trình / Bổ sung công** khi quên Check-out hoặc mất điện/đổi router.
  * **Offline-First Mobile:** Room DB cache `work_shifts` + `attendance_records` + `pending_events` (FIFO barrier, `clientSessionId`, `MAX_RETRIES`, cảnh báo Dead-Letter trên UI).
  * **Dual-Mode Payroll:** Tính công & phiếu lương tự động theo `MONTHLY_FIXED` (Full-time — cả Văn phòng lẫn Cửa hàng trưởng/Pha chế Full-time Cafe) hoặc `HOURLY_SHIFT` (Part-time / Xoay ca tính theo giờ/ca + phụ cấp đêm/lễ) + Xuất Excel/PDF trên Web Admin.
* **Phạm vi Out-of-Scope (v2.0):**
  * Ứng dụng iOS (dự kiến v2.1 dùng chung nguyên bộ REST API v1).
  * Chuyển khoản lương tự động qua ngân hàng (Bank Integration).

---

## 2. Actors & Permissions (RBAC + Multi-Tenant ABAC)

| Actor / Role | Kênh sử dụng | Quyền chính (RBAC) | Ràng buộc ABAC / Multi-Tenant |
| :--- | :---: | :--- | :--- |
| **OWNER / ADMIN** *(Chủ quán / Giám đốc)* | Web Admin + Mobile | Toàn quyền trong `organization_id`: tạo chi nhánh, cấu hình Wi-Fi/GPS, chính sách lương, chốt lương, reset thiết bị | Cô lập tuyệt đối theo `tenant_id` (`organization_id`) |
| **HR / ACCOUNTANT** | Web Admin | Quản lý nhân sự, xếp lịch ca, tổng hợp công, chạy `PayrollRun`, xuất Excel/PDF | Chỉ truy cập `organization_id` của mình; mọi sửa đổi công/lương ghi `audit_logs` |
| **MANAGER** *(Quản lý chi nhánh / Cửa hàng trưởng)* | Web Admin + Mobile | Xếp ca tuần cho chi nhánh phụ trách, duyệt nghỉ/OT/đổi ca/giải trình công, ghim GPS/Wi-Fi chi nhánh | Chỉ truy cập dữ liệu & nhân viên thuộc `branch_id` được gán; không được đổi `org_type` toàn tổ chức |
| **EMPLOYEE** *(Full-time / Part-time)* | Mobile App | Đăng ký Face gốc, xem lịch ca, Check-in/out, Break, `TEMP_OUT`/`TEMP_IN`, giải trình công, đổi ca, xem phiếu lương cá nhân | Chỉ đọc/ghi bản ghi có `user_id == JWT.sub` và `device_id` khớp `user_devices` |

---

## 3. Business Modules (7 Bounded Modules — Modular Monolith)

| Module | Trách nhiệm Cốt lõi | Bảng PostgreSQL Sở hữu | Public `contracts/` |
| :--- | :--- | :--- | :--- |
| `identity_tenant` | Tổ chức, Chi nhánh (`branch_type`), Wi-Fi APs, User, Device Binding, Auth JWT/Refresh | `organizations`, `branches`, `branch_wifi_aps`, `users`, `user_devices`, `refresh_tokens` | `TenantIdentityPort` |
| `biometrics` | Đăng ký khuôn mặt gốc & so khớp 1:1 (cô lập SDK) | `face_profiles` | `BiometricVerificationPort` |
| `scheduling` | Mẫu ca (`BreakPolicy`), lịch ca tuần, đổi ca | `shift_templates`, `work_shifts`, `shift_swaps` | `ShiftSchedulePort` |
| `attendance` | Phiên chấm công, sự kiện idempotent, giải trình công | `attendance_sessions`, `attendance_events`, `attendance_corrections` | `AttendanceQueryPort` |
| `requests_approvals` | Đơn nghỉ/OT/đổi ca/giải trình & luồng duyệt | `hr_requests`, `approval_logs` | `RequestApprovalPort` |
| `payroll` | Chính sách lương tách 2 chế độ (`MONTHLY_FIXED` / `HOURLY_SHIFT`), bảng công, chốt phiếu lương | `pay_policies`, `timesheets`, `payroll_runs`, `payslips` | `PayrollQueryPort` |
| `audit_notifications` | Kiểm toán bất biến 6 trường & thông báo Push/In-App | `audit_logs`, `notifications` | `AuditNotificationPort` |

---

## 4. Functional Requirements & Business Rules (`FR-xxx` & `BR-xxx`)

| Mã | Loại | MoSCoW | Nội dung Quy tắc / Yêu cầu | Thực thi |
| :--- | :---: | :---: | :--- | :--- |
| `FR-001` | Req | **Must** | Onboarding đa chi nhánh (`branch_type`: `OFFICE` \| `CAFE`) & chọn mô hình tổ chức (`OFFICE` \| `CAFE` \| `HYBRID` qua `POST /organizations/onboarding` và `PUT /organizations/mode` — chỉ `OWNER`/`ADMIN`); `MANAGER` chỉ cấu hình GPS/Wi-Fi trong `branch_id` được gán | `identity_tenant`, Web Admin, Mobile |
| `FR-002` | Req | **Must** | Đăng ký khuôn mặt gốc (Face Enrollment) lần đầu & khóa thiết bị (Device Binding); đổi máy phải được Quản lý duyệt Reset | `biometrics`, `identity_tenant` |
| `FR-003` | Req | **Must** | Xếp ca tuần trên Web Admin: hỗ trợ đủ 6 loại ca (`FIXED`, `ROTATING`, `SPLIT_SHIFT`, `MINI_SHIFT`, `OPEN_SHIFT`, `FLEXTIME`), ca đêm qua 00:00, `BreakPolicy`, chống trùng giờ và `Clopening Guard` | `scheduling`, Web Admin |
| `FR-004` | Req | **Must** | Chấm công 1-chạm 3 yếu tố (Online + Offline-First với `clientSessionId`), `Break`, `TEMP_OUT`/`TEMP_IN`, Heartbeat theo cấu hình ca | `attendance`, Mobile |
| `FR-005` | Req | **Must** | Luồng Giải trình / Bổ sung công (`AttendanceCorrection`) kèm ảnh bằng chứng khi quên Check-out (Auto-Close) hoặc mất mạng/rời vùng; hỗ trợ đơn `LEAVE`, `OVERTIME`, `SHIFT_SWAP`, `RESIGNATION` | `attendance`, `requests_approvals` |
| `FR-006` | Req | **Must** | Chạy tính lương (`PayrollRun`) tách 2 chính sách `MONTHLY_FIXED` (Full-time) và `HOURLY_SHIFT` (Part-time theo phút thực tế / làm tròn đối xứng / khoán ca + đêm `+30%`, OT `150%`/`200%`/`300%`/`390%`) độc lập với `OFFICE`/`CAFE` | `payroll`, Web Admin |
| `FR-007` | Req | **Must** | **UI Context Isolation:** Mobile tự hiển thị đúng chế độ phiếu lương & ca làm việc theo `employment_type` của nhân viên đang đăng nhập; Web Admin ở `HYBRID` lọc độc lập theo từng chi nhánh (`branchId`) và phạm vi chi nhánh được giao | `identity_tenant`, Mobile, Web Admin |
| `FR-008` | Req | **Must** | **Web Admin RBAC & User Provisioning:** Tài khoản đầu tiên vào Web Admin là `OWNER` sinh qua `POST /organizations/onboarding`; sau đó `OWNER`/`ADMIN`/`HR` tạo tài khoản nội bộ (`GET/POST/PUT /users`), gán `role`, `default_branch_id`, `employment_type` (`HR` không được tự tạo `OWNER`/`ADMIN`); chặn tuyệt đối `EMPLOYEE` đăng nhập Web Admin (`403 WEB_ADMIN_FORBIDDEN`) | `identity_tenant`, Web Admin |
| `BR-001` | Invariant | **Must** | **3-Factor + 1:1 Face + Device Binding:** Check-in hợp lệ khi `deviceId` đã bind + GPS trong bán kính `branch.geofence_radius` & `!isMock` + Wi-Fi BSSID thuộc `branch_wifi_aps` + Face Liveness & Match Score `>= 0.85` | `attendance`, `biometrics` |
| `BR-002` | Invariant | **Must** | **Zero-Trash & Redacted Logging:** Ảnh chụp fail xóa ngay tại thiết bị; không lưu ảnh raw/JWT ra Logcat (`Level.NONE` ở Release); token lưu trong `EncryptedSharedPreferences` | Mobile, Backend |
| `BR-003` | Invariant | **Must** | **Multi-Tenant Strict Isolation:** Mọi truy vấn DB bắt buộc lọc theo `tenant_id` (lấy từ JWT, tuyệt đối không tin `tenant_id` từ body request) | Mọi module Backend |
| `BR-004` | Policy | **Must** | **BreakPolicy & Heartbeat Coordination:** Khi phiên đang ở trạng thái `OnBreak` (`FIXED_WINDOW` hoặc `FLEXIBLE_DURATION`) hoặc `TEMP_OUT`, không ghi nhận vi phạm `OUT_OF_BOUNDS` | `attendance` |
| `BR-005` | Policy | **Must** | **Offline Queue FIFO + Idempotency + Dead-Letter UX:** Mọi event mang `eventId` UUID (server idempotent); chỉ retry `408/429/5xx/IOException` (tối đa 5 lần); dừng batch khi `CHECK_IN` chưa sync xong; báo Push/Banner nếu event rơi vào `FAILED` | Mobile `SyncWorker`, Backend |
| `BR-006` | Security | **Must** | **Immutable 6-Field Audit Trail:** Mọi thao tác duyệt giải trình công, sửa giờ công, chạy chốt lương, reset thiết bị bắt buộc ghi `audit_logs` (`actor`, `action`, `resource`, `timestamp`, `result`, `context`) — cấm UPDATE/DELETE | `audit_notifications` |
| `BR-007` | Concurrency | **Must** | **No Overlapping Shift & Optimistic Locking:** Không cho phép gán 2 `WorkShift` trùng giờ cho cùng 1 nhân viên; duyệt đơn/nhận đổi ca dùng cột `version` (`@Version`) chống race condition | `scheduling`, `requests_approvals` |

---

## 5. Acceptance Criteria Chính (`TC-xxx`, Given/When/Then)
* [ ] `TC-001` (`BR-001`): **Given** nhân viên B đứng đúng Wi-Fi/GPS nhưng dùng máy đã bind cho nhân viên A → **When** gọi `check-in` → **Then** trả `403 DEVICE_MISMATCH` hoặc `422 FACE_NOT_MATCHED` và không tạo session.
* [ ] `TC-002` (`BR-003`): **Given** Manager của Quán Cafe A có JWT hợp lệ → **When** gọi `GET /api/v1/branches/{branchOfCompanyB}/shifts` → **Then** trả `403 FORBIDDEN` (chống IDOR chéo tenant).
* [ ] `TC-003` (`FR-003`, `BR-004`): **Given** nhân viên Quán Cafe có 2 ca gãy (07:00–11:00 và 18:00–22:00) → **When** Check-out ca 1 lúc 11:02 → **Then** app mở sẵn nút Check-in cho ca 2 mà không khóa theo ngày.
* [ ] `TC-004` (`FR-004`): **Given** nhân viên ca đêm Check-in lúc 22:00 ngày 01/12 → **When** mở app lúc 06:05 ngày 02/12 → **Then** app vẫn hiển thị phiên đang mở theo `sessionId` và cho Check-out bình thường.
* [ ] `TC-005` (`BR-005`): **Given** nhân viên Check-in khi mất mạng (sinh `clientSessionId`) và phát sinh 2 Heartbeat offline → **When** có mạng lại → **Then** `SyncWorker` đẩy `CHECK_IN` trước rồi mới đẩy 2 `HEARTBEAT`, tất cả gắn đúng cùng 1 phiên trên PostgreSQL.
* [ ] `TC-006` (`FR-006`, `BR-006`): **Given** HR chạy chốt lương kỳ tháng 12 cho cả nhân viên `MONTHLY_FIXED` và `HOURLY_SHIFT` → **When** hoàn tất `PayrollRun` → **Then** sinh `Payslip` đúng công thức từng loại và ghi đủ 1 bản ghi `audit_logs` 6 trường.
* [ ] `TC-007` (`FR-003`, `FR-006`, `FR-007`): **Given** quán Cafe có Cửa hàng trưởng Full-time (`MONTHLY_FIXED`, ca cố định `FIXED`) và Barista Part-time (`HOURLY_SHIFT`, ca gãy `SPLIT_SHIFT`) → **When** Cửa hàng trưởng mở app Android hoặc HR chốt lương ở chế độ `CAFE` → **Then** Cửa hàng trưởng vẫn nhận Phiếu lương tháng cố định và Barista nhận Phiếu lương giờ, đồng thời lọc chi nhánh trên Web Admin cô lập đúng dữ liệu từng cơ sở.
* [ ] `TC-008` (`FR-001`, `FR-008`): **Given** nhân viên `EMPLOYEE` đăng nhập cổng Web Admin hoặc `MANAGER` chi nhánh A gọi `PUT /organizations/mode` hay `PUT /branches/{branchB}/location-wifi` → **When** gửi request → **Then** trả `403 FORBIDDEN` / `403 WEB_ADMIN_FORBIDDEN`; trong khi `OWNER` khởi tạo qua onboarding tạo được `MANAGER`/`HR` và đổi được `org_type`.
