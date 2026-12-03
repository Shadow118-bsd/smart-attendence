# REST API v1 CONTRACTS — SmartAttendance v2

> **Base URL:** `/api/v1` · **Format:** JSON (`application/json`)  
> **Auth:** `Authorization: Bearer <accessToken>` + Header `X-Device-Id: <deviceUuid>` (cho Mobile) + `Idempotency-Key: <uuid>` (cho mọi mutation chấm công/lương).

---

## 1. Standard Response & Error Envelope (`00-CORE §23`)
```json
// Success
{
  "success": true,
  "data": { },
  "meta": { "requestId": "req-uuid", "serverTime": "2026-12-03T08:00:00Z" }
}

// Error (RFC 7807 style)
{
  "success": false,
  "error": {
    "code": "OUTSIDE_GEOFENCE",
    "message": "Bạn đang cách chi nhánh 1.250m (giới hạn 200m).",
    "retryable": false,
    "details": { "distanceMeters": 1250, "maxRadiusMeters": 200 }
  }
}
```

### Bảng Mã Lỗi Chuẩn & Chính Sách Retry Cho Mobile
| HTTP | Error Code | `retryable` | Hành vi chuẩn của Android Client |
| :-: | :--- | :-: | :--- |
| `401` | `AUTH_TOKEN_EXPIRED` | `false` | OkHttp `Authenticator` tự gọi `POST /auth/refresh` (1 lần duy nhất) |
| `403` | `DEVICE_MISMATCH` | `false` | Khóa chấm công, hướng dẫn nhân viên gửi yêu cầu Reset thiết bị tới Quản lý |
| `409` | `SESSION_ALREADY_CLOSED` | `false` | Xóa `sessionId` cục bộ, dừng `AttendanceMonitoringService` |
| `422` | `OUTSIDE_GEOFENCE` / `UNAPPROVED_WIFI_BSSID` / `MOCK_LOCATION_REJECTED` / `FACE_NOT_MATCHED` | `false` | Thực thi Zero-Trash, hiện `dialog_attendance_error`, **không** đẩy vào Offline Queue |
| `422` | `CLOCK_SKEW_EXCEEDED` | `false` | Nhắc bật "Ngày & giờ tự động" trên Android |
| `408`/`429`/`5xx` | `TRANSIENT_ERROR` | `true` | Lưu vào Room DB `pending_events` và để `SyncWorker` retry backoff (tối đa 5 lần) |

---

## 2. Endpoints Trọng Yếu Theo 7 Modules

### A. `identity_tenant` (Auth, Onboarding & Multi-Branch)
* `POST /api/v1/auth/login` → Body `{ email, password, clientPlatform?: "MOBILE" | "WEB_ADMIN" }`. Trả `accessToken`, `refreshToken`, `user` (kèm `role`, `employmentType`), `assignedBranches[]` (kèm `branchType`: `OFFICE` | `CAFE`), và `orgType` (`OFFICE` | `CAFE` | `HYBRID`). **Lưu ý RBAC cho Member 2:** Nếu `clientPlatform == "WEB_ADMIN"` và `user.role == "EMPLOYEE"`, backend **bắt buộc** trả HTTP `403 WEB_ADMIN_FORBIDDEN`.
* `POST /api/v1/auth/refresh` → Đổi cặp token mới (token rotation, thu hồi token cũ).
* `POST /api/v1/organizations/onboarding` → Khởi tạo tổ chức mới (`organizationName`, `orgType`), chi nhánh đầu tiên (`branchName`, `branchType`) và tài khoản **`OWNER`** đầu tiên (`ownerName`, `email`, `password`), trả về `LoginData` để vào Web Admin.
* `GET/PUT /api/v1/organizations/mode` → Xem mô hình tổ chức; **chỉ `OWNER`/`ADMIN`** mới được gọi `PUT` để đổi mô hình (`OFFICE` | `CAFE` | `HYBRID`), `MANAGER`/`HR` gọi sẽ bị trả `403 FORBIDDEN`.
* `GET/POST /api/v1/users` & `PUT /api/v1/users/{userId}/access` → Dành cho `OWNER`/`ADMIN`/`HR` quản lý nhân sự, tạo tài khoản (`ADMIN`, `HR`, `ACCOUNTANT`, `MANAGER`, `EMPLOYEE`), gán `defaultBranchId` & `employmentType` (`HR` không được tự tạo `OWNER`/`ADMIN`). `MANAGER` chỉ gọi `GET` xem nhân sự thuộc chi nhánh mình phụ trách.
* `PUT /api/v1/branches/{branchId}/location-wifi` → `OWNER`/`ADMIN` hoặc `MANAGER` **đúng chi nhánh đó** bấm cập nhật GPS + Wi-Fi BSSID (`MANAGER` sửa chi nhánh khác trả `403 BRANCH_ACCESS_DENIED`).
* `POST /api/v1/devices/reset-request` & `POST /api/v1/devices/{userId}/approve-reset` → Luồng đổi điện thoại an toàn.

### B. `biometrics` (Face Enrollment & 1:1 Verification)
* `POST /api/v1/biometrics/enroll` → Đăng ký khuôn mặt gốc (yêu cầu Liveness + góc thẳng `<= 30°`, lưu vector mã hóa, không lưu ảnh raw nếu policy tắt).

### C. `scheduling` (Roster, Ca Gãy & Ca Đêm)
* `GET /api/v1/shifts/my-upcoming?from=...&to=...` → Mobile tải lịch ca 7 ngày tới và cache vào Room DB `work_shifts` (dùng được khi offline).
* `POST /api/v1/shifts/templates` & `POST /api/v1/shifts/roster/bulk` → Web Admin tạo mẫu ca (`BreakPolicy`) và xếp lịch tuần hàng loạt.
* `POST /api/v1/shifts/{shiftId}/swap-requests` → Nhân viên quán cafe gửi yêu cầu đổi ca.

### D. `attendance` (Core Check-In/Out, Break, Temp-Out, Heartbeat & Correction)
* `POST /api/v1/attendance/check-in` — Body gồm `eventId`, `clientSessionId` *(UUID do client sinh cho offline)*, `workShiftId`, `branchId`, `clientTimestamp`, `face`, `wifi`, `location`. Idempotent theo `eventId`.
* `POST /api/v1/attendance/check-out` — Neo theo `sessionId` hoặc `clientSessionId`.
* `POST /api/v1/attendance/heartbeat` — Neo theo `sessionId` hoặc `clientSessionId`; trả `status ∈ {PRESENT, ON_BREAK, TEMPORARILY_AWAY, OUT_OF_BOUNDS}`.
* `POST /api/v1/attendance/break/start` & `POST /api/v1/attendance/break/end` — Cho `BreakPolicy = FLEXIBLE_DURATION`.
* `POST /api/v1/attendance/temp-out` & `POST /api/v1/attendance/temp-in` — Ra ngoài việc gấp & quay lại (siết 3 yếu tố).
* `POST /api/v1/attendance/corrections` — Nhân viên gửi Giải trình / Bổ sung công khi quên Check-out hoặc quán mất điện.

### E. `requests_approvals` & `payroll`
* `POST /api/v1/requests` (`LEAVE` | `OVERTIME` | `SHIFT_SWAP` | `CORRECTION` | `RESIGNATION`), `POST /api/v1/requests/{id}/cancel`, `POST /api/v1/approvals/{id}/decision` (`APPROVE` | `REJECT` kèm `expectedVersion` chống race condition).
* `POST /api/v1/payroll/runs` (Web Admin chốt lương kỳ), `GET /api/v1/payroll/my-timesheets`, `GET /api/v1/payroll/my-timesheet-details`, `GET /api/v1/payroll/my-payslips`, `GET /api/v1/payroll/my-payslip-details`.

### F. Extended Mobile UX Contracts (Đồng bộ 24 màn hình Figma)
* `GET /api/v1/users/me`, `POST /api/v1/auth/change-password`, `POST /api/v1/auth/logout` — Hồ sơ chi tiết, bảo mật tài khoản & đăng xuất.
* `GET /api/v1/directory/employees` — Danh bạ nội bộ kèm trạng thái hiện diện trực tiếp.
* `GET /api/v1/notifications`, `POST /api/v1/notifications/read-all`, `GET /api/v1/attendance/violations` — Trung tâm thông báo & danh sách cảnh báo vi phạm để giải trình.
* `GET /api/v1/shifts/weekly`, `GET /api/v1/shifts/{shiftId}/swap-candidates` — Lịch phân ca 7 ngày & danh sách đồng nghiệp rảnh lịch đổi ca.
* `GET /api/v1/manager/live-presence` — Bảng hiện diện trực tiếp theo ca (RBAC `MANAGER`/`OWNER`).
