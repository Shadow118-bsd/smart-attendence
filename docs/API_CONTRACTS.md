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
| `422` | `CHECK_IN_TOO_EARLY` | `false` | Chặn vào ca trước `scheduledStartAt - 15 phút`, hiển thị thông báo giờ mở check-in, **không** retry |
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
* `GET /api/v1/biometrics/status` → Hồ sơ của tài khoản hiện tại trên điện thoại đã liên kết. `data` gồm `faceProfileId`, `status`, `modelVersion`, `enrolledAt`, `reenrollmentApproved`. `NOT_ENROLLED` nghĩa là chưa có hồ sơ và các trường hồ sơ trả `null`. `ENROLLED` nghĩa là hồ sơ đang hoạt động và tương thích với mô hình hiện tại. `REENROLLMENT_REQUIRED` nghĩa là hồ sơ đã tồn tại nhưng đã bị thu hồi, thiếu mã khóa mã hóa hoặc dùng phiên bản mô hình khác. Trạng thái này giữ thông tin hồ sơ hiện có. Nhân viên cần được phê duyệt đăng ký lại trước khi gửi mẫu mới. `reenrollmentApproved` cho biết quyền đăng ký lại của phiên bản hồ sơ hiện tại đã được cấp và còn hiệu lực sử dụng.
* `POST /api/v1/biometrics/enroll` → Gửi `Idempotency-Key` UUID và body `{ "face": <FaceEvidence> }`. Backend lưu một mẫu mã hóa cho mỗi tài khoản trong tenant. Mẫu đang hoạt động chỉ được thay khi có quyền đăng ký lại cho đúng hồ sơ hiện tại. Thành công trả `200`, `data` gồm `faceProfileId`, `status: "ACTIVE"`, `modelVersion`, `enrolledAt`.
  Khi gửi lại, backend kiểm tra thiết bị và chữ ký trước khi đối chiếu biên nhận. Thiết bị không hợp lệ trả `403 DEVICE_MISMATCH`. Chữ ký không hợp lệ trả `422 INVALID_FACE_EVIDENCE`. Khi cả hai kiểm tra đều đạt, backend trả `409 IDEMPOTENCY_CONFLICT` nếu cùng mã yêu cầu nhưng thiết bị hoặc bằng chứng khác biên nhận đã lưu. Nếu trùng khớp, backend trả lại kết quả lần đầu.
* API đang chạy thật dùng `BiometricVerificationPort` cho chấm công. Điểm cosine `>= 0.85` được tính ở máy chủ theo `BR-001`. Dữ liệu lưu cho sự kiện chỉ chứa kết quả nghiệp vụ, thời gian và định danh. Dữ liệu sinh trắc, chữ ký và điểm gửi từ máy khách không được lưu với sự kiện.
* Các lỗi sinh trắc gồm `400 INVALID_REQUEST`, `403 DEVICE_MISMATCH`, `409 FACE_ALREADY_ENROLLED`, `409 CAPTURE_ALREADY_USED`, `422 INVALID_FACE_EVIDENCE`, `422 FACE_PROFILE_REQUIRED`, `422 FACE_MODEL_MISMATCH`, `422 FACE_NOT_MATCHED` và `503 SERVICE_UNAVAILABLE` nếu thiếu dịch vụ phụ thuộc. `dev-stub` giữ hợp đồng mẫu riêng để thử giao diện.

#### `FaceEvidence` cho Android và backend

| Trường | Kiểu và ý nghĩa |
| :--- | :--- |
| `captureId` | UUID mới cho mỗi lượt quét. Khi retry dùng lại toàn bộ gói bằng chứng đã ký. |
| `capturedAt` | Thời điểm quét UTC theo ISO 8601, chính xác đến mili giây. Với chấm công phải bằng `clientTimestamp`. |
| `modelVersion` | Phiên bản mô hình và tiền xử lý đã được cấu hình phía máy chủ. |
| `embedding` | Mảng số float32 hữu hạn, độ dài theo cấu hình mô hình, có chuẩn L2 khác 0. |
| `livenessPassed`, `maxAbsPoseDegrees` | Boolean từ kiểm tra nhiều khung hình và số nguyên độ lệch góc tối đa của lượt quét được chấp nhận. Yêu cầu `true` và từ 0 đến 30 độ. |
| `signature` | Chữ ký ECDSA P-256/SHA-256 định dạng DER, mã hóa Base64URL không padding. Khóa công khai do M2 xác nhận cho thiết bị đang liên kết. |

Thông điệp chữ ký là các dòng UTF-8 nối bằng LF, không có LF cuối. Thứ tự là `smartattendance-face-v1`, tenant UUID, user UUID, device UUID, `ENROLL` hoặc loại sự kiện, UUID của `Idempotency-Key`/`eventId`, UUID của `captureId`, `capturedAt` dạng epoch milliseconds, `modelVersion`, `true`/`false`, `maxAbsPoseDegrees` dạng số nguyên, và SHA-256 của mảng float32 big-endian dạng hex chữ thường. UUID dùng biểu diễn chữ thường có dấu gạch nối. Máy chủ đối chiếu tài khoản và thiết bị từ phiên xác thực trước khi kiểm tra chữ ký. Cần kiểm thử chống giả mạo trên điện thoại để xác nhận độ tin cậy của liveness.

M2 triển khai `BiometricPlatformPort` cho JWT, thiết bị, quyền duyệt và audit. Sau quyết định duyệt thành công, `requests_approvals` gọi `BiometricReenrollmentPort` bằng ID quyết định, actor, tenant và tài khoản đích. Quyền dùng một lần, gắn với phiên bản hồ sơ hiện có, kể cả khi hồ sơ đã bị thu hồi. Ghi lần lượt audit phê duyệt và thay hồ sơ trong giao dịch của mỗi thao tác.

### C. `scheduling` (Roster, Ca Gãy & Ca Đêm)
* `GET /api/v1/shifts/my-upcoming?from=...&to=...` → Mobile tải lịch ca 7 ngày tới và cache vào Room DB `work_shifts` (dùng được khi offline).
* `POST /api/v1/shifts/templates` & `POST /api/v1/shifts/roster/bulk` → Web Admin tạo mẫu ca (`BreakPolicy`) và xếp lịch tuần hàng loạt.
* `POST /api/v1/shifts/{shiftId}/swap-requests` → Nhân viên quán cafe gửi yêu cầu đổi ca.

### D. `attendance` (Core Check-In/Out, Break, Temp-Out, Heartbeat & Correction)
* `POST /api/v1/attendance/check-in` — Body gồm `eventId`, `clientSessionId` *(UUID do client sinh cho offline)*, `workShiftId`, `branchId`, `clientTimestamp`, `face`, `wifi`, `location`. Idempotent theo `eventId`.
* `POST /api/v1/attendance/check-out` — Neo theo `sessionId` hoặc `clientSessionId`, gửi `eventId`, `clientTimestamp`, `face`, `wifi`, `location`. Backend lấy chi nhánh từ phiên check-in. `CHECK_IN`, `CHECK_OUT` và `TEMP_IN` yêu cầu Wi-Fi/GPS hợp lệ của chi nhánh đó. `TEMP_OUT` yêu cầu lý do và xác minh khuôn mặt. `Idempotency-Key` nếu gửi phải bằng `eventId`.
* `GET /api/v1/attendance/active-session` — Thiết bị đã liên kết đọc phiên đang mở của chính tài khoản để tiếp tục ca sau đổi máy. Trả `data: null` khi không có phiên mở. Phiên đang mở trả thêm `heartbeatEnabled`, `maxTempOutCount` theo chi nhánh và `timing` theo phiên. Các mốc thời gian dùng ISO 8601. `fixedBreakStartAt`, `fixedBreakEndAt` xác định khung nghỉ. `completedBreakSeconds` cộng các lượt nghỉ đã kết thúc, `breakStartedAt` là mốc lượt đang nghỉ. `tempOutCount` gồm cả lượt đang mở, `tempOutStartedAt` là mốc lượt ra ngoài hiện tại. `maxBreakMinutes` và `maxTempOutMinutes` dùng giới hạn đã lưu khi vào ca, null khi chưa đặt. `heartbeatIntervalMinutes` và `lastHeartbeatAt` dùng để tiếp tục giám sát. Giới hạn số lần bằng 0 khóa lượt mới, không chặn lượt quay lại.
* `POST /api/v1/attendance/heartbeat` — Neo theo `sessionId` hoặc `clientSessionId`; trả `status ∈ {PRESENT, ON_BREAK, TEMPORARILY_AWAY, OUT_OF_BOUNDS}`.
* `POST /api/v1/attendance/break/start` & `POST /api/v1/attendance/break/end` — Cho `BreakPolicy = FLEXIBLE_DURATION`.
* `POST /api/v1/attendance/temp-out` & `POST /api/v1/attendance/temp-in` — Ra ngoài việc gấp & quay lại (siết 3 yếu tố).
* `POST /api/v1/attendance/corrections` — Gửi `Idempotency-Key` UUID và `{ workShiftId, sessionId?, requestedCheckIn?, requestedCheckOut?, reason, kind, evidenceId? }`. Tối thiểu một giờ đề nghị. Thiếu ảnh được chấp nhận với `EXPIRED_OFFLINE_SYNC` khi đã quá hạn hoặc `LOST_PREVIOUS_DEVICE` khi thiết bị hiện tại đã thay thiết bị cũ. `OTHER` cần `evidenceId` thuộc tài khoản hiện tại. Thành công trả `correctionId` và trạng thái `PENDING` của lúc nộp. M2 gọi `AttendanceCorrectionPort` khi duyệt hoặc từ chối, kèm `expectedVersion`.

`wifi` gồm `bssid`. `location` gồm `latitude`, `longitude`, `isMock`. Yêu cầu dùng `X-Device-Id` UUID. Check-in trước `scheduledStartAt - 15 phút` bị trả `422 CHECK_IN_TOO_EARLY`; lượt vào sớm hợp lệ trong khung 15 phút lưu giờ quét thực tế nhưng giờ công thường và tính lương bắt đầu từ `scheduledStartAt` (phần làm thêm trước ca nếu có xử lý qua đơn OT được duyệt). Check-in hoặc check-out chưa được máy chủ ghi nhận sau `scheduledEndAt + 24h` bị trả `422 OFFLINE_SYNC_EXPIRED`. Truy vấn phát lại kết quả đã ghi nhận trước khi kiểm tra hạn. Check-out tới sau tự đóng ca trả kết quả `CHECKED_OUT` khi có thể cập nhật, hoặc `PENDING_REVIEW` khi bảng công đã duyệt điều chỉnh hoặc chốt. Trường `status` mô tả trạng thái phiên và trường `outcome` mô tả kết quả xử lý. Đồng bộ gửi check-in trước, dùng `clientSessionId` để tìm đúng phiên. Thời điểm nhận dựa trên đồng hồ máy chủ.

Các endpoint thực của M3 giới hạn JSON gửi lên ở 64 KiB và trả `413 PAYLOAD_TOO_LARGE` khi vượt giới hạn. `break/start`, `break/end` và `heartbeat` xác thực thiết bị và phiên. Heartbeat nhận `insideBranchGeofence` và giữ trạng thái khi đang nghỉ hoặc ra ngoài có phép. Điểm tích hợp xác nhận quyền thiết bị, dữ liệu lịch ca và xử lý duyệt qua các hợp đồng liệt kê trong [nhật ký M3](./MEMBER_3_TRACKING.md).

Các sự kiện offline gửi đúng thứ tự với thời điểm trước lúc tự đóng vẫn có thể bổ sung timeline của ca. Phiên giữ trạng thái `PENDING_CORRECTION` cho đến khi xử lý check-out hợp lệ hoặc hoàn tất duyệt điều chỉnh.

**Tích hợp attendance M3 bản 11**

- M1 gửi thêm `additionalEvidenceIds` cho các tệp bổ trợ và `lateSubmissionReason` khi quá 48 giờ từ lần đầu thông báo xuất hiện trong app. `evidenceId` là ảnh chính khi bắt buộc. M3 trả `INVALID_REQUEST` nếu thiếu lý do nộp muộn và `CORRECTION_EVIDENCE_REQUIRED` nếu bằng chứng không hợp lệ.
- M1 đọc đơn của nhân viên qua `GET /api/v1/attendance/corrections/{id}`. Khi quản lý yêu cầu bổ sung, nhân viên gửi `POST /api/v1/attendance/corrections/{id}/supplement` với `expectedVersion` và `checkIn` hoặc `checkOut` còn thiếu. Hợp đồng trả giờ thực tế, giờ đề nghị, lý do, mã bằng chứng và phiên bản khi đọc lại đơn.
- M2 ghi mốc thông báo qua `noticeVisible`, kiểm tra quyền khi đọc qua `review`, yêu cầu bổ sung qua `requestSupplement` và duyệt hoặc từ chối kèm phiên bản qua `decide`. Khi duyệt ngoại lệ của kỳ đã khóa, adapter `forwardIfPeriodLocked` chuyển sang quy trình điều chỉnh kỳ trong cùng giao dịch. Các quyết định vượt vùng dùng `applyVerifiedInterval` kèm mã quyết định và khoảng đã xác minh.
- `GET /api/v1/attendance/violations` đọc theo danh tính và thiết bị của nhân viên. Với cảnh báo vượt vùng, `awayWindow` hiển thị mốc tín hiệu đầu và cuối. `awayMinutes` có thể rỗng khi chưa xác minh. `remainingHoursToAppeal` có giá trị khi đã có mốc thông báo giải trình cho ca thiếu check-out.
- Backend quản lý M2 gọi `AttendanceQueryPort.presence` với các cặp người–ca đã kiểm tra quyền theo tenant và chi nhánh. M3 trả trạng thái phiên, heartbeat cuối, mất tín hiệu sau hai chu kỳ, cảnh báo đã xác nhận và mốc quay lại quá hạn. M2 cung cấp lịch còn hiệu lực, nghỉ phép và đổi ca để phân biệt thiếu check-in với cần xác minh vắng mặt. `confirmAbsence` ghi quyết định quản lý sau hạn đồng bộ.
- Khi theo dõi đang bật, `enqueueGeofenceNotice` chuyển lần nhắc đầu cho nhân viên và lần xác nhận cho nhân viên cùng quản lý. M2 tiếp nhận trong giao dịch và chống gửi trùng theo mã cảnh báo và giai đoạn. `enqueueMissingCheckout` dùng mã phiên để gửi thông báo giải trình một lần.

### E. `requests_approvals` & `payroll`
* `POST /api/v1/requests` (`LEAVE` | `OVERTIME` | `SHIFT_SWAP` | `CORRECTION` | `RESIGNATION`), `POST /api/v1/requests/{id}/cancel`, `POST /api/v1/approvals/{id}/decision` (`APPROVE` | `REJECT` kèm `expectedVersion` chống race condition).
* `POST /api/v1/payroll/runs` (Web Admin chốt lương kỳ), `GET /api/v1/payroll/my-timesheets`, `GET /api/v1/payroll/my-timesheet-details`, `GET /api/v1/payroll/my-payslips`, `GET /api/v1/payroll/my-payslip-details`.

**Payroll M3 v1** — Dùng envelope chung, ngày ISO theo múi giờ tổ chức, hai đầu kỳ tính cả ngày. Tenant và người dùng lấy từ xác thực. Không nhận tenant từ body.

Hai API POST xem trước và chốt lương cùng API PUT chính sách nhận tối đa 65.536 byte JSON. Vượt giới hạn trả `413 PAYLOAD_TOO_LARGE`, kể cả khi thiếu `Content-Length`. Theo [Attendance 4.10](modules/attendance/REQUIREMENTS.md), đơn ngoại lệ nộp quá hạn đang chờ duyệt không tự chặn chốt. Các điều kiện về dữ liệu công vẫn áp dụng. Khi duyệt sau khi khóa, hệ thống chuyển sang quy trình điều chỉnh kỳ đã khóa.

* OWNER, ADMIN, HR, ACCOUNTANT, MANAGER có quyền mọi chi nhánh liên quan dùng `POST /api/v1/payroll/runs/preview` với `{periodStart, periodEnd, branchId?}` cho tuần thứ Hai hoặc tháng lịch. Trả `{previewVersion, employees:[{employeeId, due, issues:[{shiftId, reason}]}]}`. Danh sách lỗi rỗng là đủ điều kiện. Xem trước chỉ đọc.
* `POST /api/v1/payroll/runs` cùng hai ngày, tùy chọn branchId, previewVersion và employeeIds. Chọn người cần phiên bản xem trước, bỏ danh sách nghĩa là chốt toàn bộ nhóm còn lại khi đủ điều kiện. Trả 201 với payrollRunId, periodStart, periodEnd, payslipCount, status. Web Admin M2 cần gửi Idempotency-Key UUID cho chốt và cập nhật.
* OWNER/ADMIN dùng `PUT /api/v1/payroll/policies/{id}` với name, employmentType (MONTHLY_FIXED/HOURLY_SHIFT), baseRate (VND/tháng, giờ hoặc ca), roundingRule (ACTUAL_MINUTES/ROUND_15_MIN/PER_SHIFT_FLAT), effectiveFrom, effectiveTo, employeeIds và version (0 khi tạo). Trả id, version. Không ghi đè lịch sử đã khóa.
* Mobile dùng thiết bị liên kết. Hai API công trả đối tượng tháng hiện tại, đánh dấu DRAFT khi tạm tính. Hai API phiếu trả mảng lịch sử LOCKED/PAID, không có dữ liệu trả []. Phút tính theo thời gian, số tiền VND. Trường chi tiết tương thích MobileExtendedApi.
* 400 sai định dạng/thiếu khóa, 401 chưa xác thực, 403 sai quyền hoặc thiết bị, 409 dữ liệu thay đổi hoặc khóa trùng khác nội dung, 422 chưa đủ điều kiện, 503 thiếu nguồn. Cùng actor, thao tác, khóa và nội dung đã chốt trả lại kết quả sau khi kiểm quyền.

### F. Extended Mobile UX Contracts (Đồng bộ 24 màn hình Figma)
* `GET /api/v1/users/me`, `POST /api/v1/auth/change-password`, `POST /api/v1/auth/logout` — Hồ sơ chi tiết, bảo mật tài khoản & đăng xuất.
* `GET /api/v1/directory/employees` — Danh bạ nội bộ kèm trạng thái hiện diện trực tiếp.
* `GET /api/v1/notifications`, `POST /api/v1/notifications/read-all`, `GET /api/v1/attendance/violations` — Trung tâm thông báo & danh sách cảnh báo vi phạm để giải trình.
* `GET /api/v1/shifts/weekly`, `GET /api/v1/shifts/{shiftId}/swap-candidates` — Lịch phân ca 7 ngày & danh sách đồng nghiệp rảnh lịch đổi ca.
* `GET /api/v1/manager/live-presence` — Bảng hiện diện trực tiếp theo ca (RBAC `MANAGER`/`OWNER`).
