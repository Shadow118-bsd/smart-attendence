# PHÂN CHIA MODULE CHO 3 THÀNH VIÊN — SmartAttendance v2

> **Version:** 2.0.0 · **Architecture:** Level 2 Modular Monolith + Web Admin + Android Native Java  
> **Nguyên tắc phối hợp:** Mỗi thành viên sở hữu độc quyền các thư mục/module của mình; giao tiếp giữa các module Backend bắt buộc đi qua `modules/<name>/contracts/` (kiểm tra tự động bằng ArchUnit) và giữa Mobile ↔ Backend đi qua [API_CONTRACTS.md](./API_CONTRACTS.md).

---

## 1. Bảng Phân Công Trách Nhiệm 3 Thành Viên

| Thành viên | Vai trò chính | Thư mục / Module sở hữu độc quyền | Bảng DB / Lưu trữ sở hữu | Hợp đồng giao tiếp (Contracts) |
| :--- | :--- | :--- | :--- | :--- |
| **Member 1** | **Android Employee & Manager App + Evidence Collector** | Toàn bộ `mobile/` (Android Native Java 17) | **Room DB (Local):** `work_shifts`, `attendance_records`, `pending_events`<br>**EncryptedSharedPreferences:** JWT, `deviceId`, `clientSessionId`, `branchConfigs` | Gọi REST API v1 của M2/M3 theo [API_CONTRACTS.md](./API_CONTRACTS.md) |
| **Member 2** | **Backend Core Platform, Multi-Tenant, Scheduling & Web Admin** | `backend/modules/`:<br>• `identity_tenant`<br>• `scheduling`<br>• `requests_approvals`<br>• `audit_notifications`<br>Toàn bộ `web-admin/` (Next.js TS) & `infra/` | `organizations`, `branches`, `branch_wifi_aps`, `users`, `user_devices`, `refresh_tokens`, `shift_templates`, `work_shifts`, `shift_swaps`, `hr_requests`, `approval_logs`, `audit_logs`, `notifications` | Công bố `TenantIdentityPort`, `ShiftSchedulePort`, `RequestApprovalPort`, `AuditNotificationPort` |
| **Member 3** | **Biometrics 1:1, Context-Aware Attendance Engine & Dual-Mode Payroll** | `backend/modules/`:<br>• `biometrics`<br>• `attendance`<br>• `payroll` | `face_profiles`, `attendance_sessions`, `attendance_events`, `attendance_corrections`, `pay_policies`, `payroll_runs`, `payslips` | Công bố `BiometricVerificationPort`, `AttendanceQueryPort`, `PayrollQueryPort` |

---

## 2. Luồng Phối Hợp Khép Kín Giữa 3 Thành Viên

```mermaid
flowchart LR
  M1["Member 1<br/>Android App (Java 17)<br/>GPS 4 tầng + Wi-Fi BSSID + MLKit + Offline Queue"]
  M2["Member 2<br/>Spring Boot Platform + Web Admin<br/>Auth/Device, Multi-Branch, Roster, Approvals, Audit"]
  M3["Member 3<br/>Spring Boot Core Engines<br/>Biometrics 1:1, Attendance State Machine, Dual-Mode Payroll"]

  M1 -- "REST API v1 (JWT + DeviceId + eventId)" --> M2
  M2 -- "Gọi qua contracts/ (Biometric & Attendance Ports)" --> M3
  M3 -- "Đọc Branch/Shift & Ghi Audit/Push qua contracts/" --> M2
  M2 -- "JSON Response + FCM Push (Cảnh báo / Phiếu lương)" --> M1
```

---

## 3. Lộ Trình Tích Hợp Theo Vertical Slice (3 Mốc Chốt Chung)

| Slice | Mục tiêu chung | Việc của Member 1 (`mobile/`) | Việc của Member 2 (`backend` + `web-admin`) | Việc của Member 3 (`backend` Engines) |
| :-: | :--- | :--- | :--- | :--- |
| **Slice 1** | **Onboarding, Auth & Multi-Branch** | Login JWT + Refresh `Authenticator`, `EncryptedSharedPreferences`, Device Binding, nút Quản lý **"Ghim GPS + Wi-Fi BSSID"** | API `auth/login`, `auth/refresh`, `organizations/onboarding`, `branches/{id}/location-wifi`, `devices/reset` + Web Admin Onboarding | `biometrics` Enrollment API (`POST /biometrics/enroll`) & mã hóa Face Embedding |
| **Slice 2** | **Roster, Check-in 3 Yếu Tố, Ca Gãy & Ca Đêm** | Cache `work_shifts` vào Room DB, Check-in/out 3 yếu tố, `Break` (`FLEXIBLE_DURATION`), `TEMP_OUT`/`TEMP_IN`, Heartbeat theo ca, Offline Queue FIFO + Dead-Letter UI | API `shifts/templates`, `shifts/roster/bulk`, `shifts/my-upcoming`, `shifts/swap` + Web Admin Xếp ca tuần | `attendance` State Machine 7 trạng thái, Idempotency `eventId`, `clientSessionId`, Clock Skew Guard, Auto-Close ca quên checkout |
| **Slice 3** | **Giải Trình, Phê Duyệt & Lương 2 Chế Độ** | Màn hình Giải trình công, Đơn nghỉ/OT/Đổi ca, Duyệt nhanh cho Manager (RBAC UI), Xem Bảng công & Phiếu lương (`MONTHLY_FIXED` / `HOURLY_SHIFT`) | API `requests`, `approvals/{id}/decision` (Optimistic Locking), `audit_logs`, FCM Push + Web Admin Duyệt & Xuất Excel/PDF lương | `payroll` Engine 2 chiến lược (`MONTHLY_FIXED` Công ty vs `HOURLY_SHIFT` Quán Cafe + phụ cấp đêm/lễ) & `PayrollRun` ACID |

---

## 4. Quy Tắc Chống Xung Đột Git & Hợp Đồng

> [!WARNING]
> **Ghi Chú Tích Hợp Quan Trọng — ĐÃ CODE BACKEND MẪU (STUB) CHO ĐỦ 3 SLICE (1, 2, 3):**
> * Để Member 1 test App Android ngay mà không phải chờ Member 2/3, hệ thống đã có sẵn **Backend mẫu in-memory** chạy dưới Spring profile **`dev-stub`** tại:
>   * `backend/src/main/java/com/smartattendance/stub/Slice1StubController.java` *(Auth, Refresh, Branch GPS/Wi-Fi, Biometrics Enroll)*
>   * `backend/src/main/java/com/smartattendance/stub/Slice2StubController.java` *(Shifts Upcoming, Check-in/out Idempotent, Break, Temp-Out/In, Heartbeat)*
>   * `backend/src/main/java/com/smartattendance/stub/Slice3StubController.java` *(Corrections, Requests, Approvals RBAC + Optimistic Lock 409, Dual-Mode Payroll)*
>   * `backend/src/main/java/com/smartattendance/stub/StubSecurityConfig.java` & `application-dev-stub.yml`
> * **Lệnh chạy Backend mẫu:** `cd d:\smart-attendence-v2\backend` → `mvn spring-boot:run "-Dspring-boot.run.profiles=dev-stub"`
> * **Khi Member 2 & Member 3 ghép code thật:** Thay thế lần lượt các endpoint trong `Slice1StubController`, `Slice2StubController` & `Slice3StubController` bằng implementation thật nối PostgreSQL trong `modules/`, chạy profile mặc định, rồi xóa gói `com.smartattendance.stub`.
>
> ### `[RBAC & SYNC NOTE FOR MEMBER 2 & MEMBER 3 — BẮT BUỘC KHI LÀM MODULE THẬT]`
> * **1. Chặn `EMPLOYEE` ở cổng Web Admin (`identity_tenant` — Member 2):**
>   * Bản stub hiện tại đã chặn `role = EMPLOYEE` khi login với `clientPlatform = "WEB_ADMIN"` (trả HTTP `403 WEB_ADMIN_FORBIDDEN`), đồng thời Web Admin chặn tiếp ở `handleLogin`.
>   * Khi Member 2 viết Spring Security thật thay `StubSecurityConfig`, **bắt buộc** giữ nguyên quy tắc `REQ-ATZ-01` (Deny-by-Default): `POST /api/v1/auth/login` khi `clientPlatform == "WEB_ADMIN"` chỉ cấp token cho `OWNER`, `ADMIN`, `HR`, `ACCOUNTANT`, `MANAGER`; tài khoản `EMPLOYEE` chỉ được đăng nhập Mobile App (`MOBILE`).
> * **2. Khóa thẩm quyền `OWNER` vs `MANAGER` (Branch ABAC) & Onboarding/User CRUD (`identity_tenant` — Member 2):**
>   * `POST /api/v1/organizations/onboarding` tạo tổ chức + chi nhánh đầu tiên + tài khoản `OWNER` đầu tiên (lưu PostgreSQL thay cho in-memory stub).
>   * `GET/POST/PUT /api/v1/users` cho phép `OWNER`/`ADMIN`/`HR` cấp tài khoản nội bộ, gán `role`, `default_branch_id`, `employment_type` (cấm `HR` tự cấp `OWNER`/`ADMIN`); mọi thay đổi phải ghi `audit_logs`.
>   * `PUT /api/v1/organizations/mode` **chỉ dành cho `OWNER`/`ADMIN`**; `MANAGER` chỉ nhận `assignedBranches[]` thuộc quyền mình và chỉ được sửa GPS/Wi-Fi / xem dashboard trong phạm vi chi nhánh đó (`403 BRANCH_ACCESS_DENIED` nếu vượt quyền).
> * **3. Phân quyền Endpoint `scheduling` & `payroll` (Member 2 & 3):**
>   * Bảo vệ `@PreAuthorize` phía Backend cho `POST /shifts/templates` & `POST /shifts/roster/bulk` (`OWNER/ADMIN/HR/MANAGER`), `POST /approvals/*/decision` (`OWNER/ADMIN/HR/MANAGER`), `POST /payroll/runs` (`OWNER/ADMIN/HR/ACCOUNTANT/MANAGER`) và lọc đúng `tenant_id` / `branch_id`.
> * **4. Đồng bộ UI theo `orgType` & `branchType` (`scheduling` — Member 2):**
>   * Web Admin `RosterPanel` đã tự đồng bộ mẫu ca mặc định theo chi nhánh/mô hình (`OFFICE` → `FIXED`/`FIXED_WINDOW`, `CAFE` → `MINI_SHIFT`/`FLEXIBLE_DURATION`). Backend module `scheduling` cần lọc `ShiftTemplate` theo `branchId`/`branchType` khi trả danh sách về Web Admin.

1. **Nhánh Git theo thành viên:** `feat/m1-*`, `feat/m2-*`, `feat/m3-*`.
2. **Đóng băng Schema & Contract trước mỗi Slice:** Mọi thay đổi trong [API_CONTRACTS.md](./API_CONTRACTS.md) hoặc `V*__*.sql` phải thống nhất giữa 3 thành viên trước khi merge.
3. **CI Gate bắt buộc xanh trước khi merge:**
   * Member 1: `./gradlew testDebugUnitTest lintDebug`
   * Member 2 & 3: `./mvnw test` (gồm ArchUnit khóa `modules/*/internal/` + Testcontainers PostgreSQL) & `npm run typecheck lint` (`web-admin/`).
