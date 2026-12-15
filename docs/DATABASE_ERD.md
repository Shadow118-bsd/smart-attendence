# DATABASE ERD & SCHEMA DESIGN — SmartAttendance v2 (PostgreSQL 16+)

> **Engine:** PostgreSQL 16+ · **Migration Tool:** Flyway (`backend/src/main/resources/db/migration/`)  
> **Multi-Tenant Strategy:** Shared Database, Shared Schema với bắt buộc cột `tenant_id UUID NOT NULL` + Composite Index `(tenant_id, ...)` trên mọi bảng nghiệp vụ.

---

## 1. Entity Relationship Diagram (Mermaid)

```mermaid
erDiagram
    ORGANIZATIONS ||--o{ BRANCHES : "has"
    ORGANIZATIONS ||--o{ USERS : "employs"
    ORGANIZATIONS ||--o{ SHIFT_TEMPLATES : "defines"
    ORGANIZATIONS ||--o{ PAY_POLICIES : "configures"
    BRANCHES ||--o{ BRANCH_WIFI_APS : "allows"
    BRANCHES ||--o{ WORK_SHIFTS : "hosts"
    USERS ||--o{ USER_DEVICES : "binds"
    USERS ||--o| FACE_PROFILES : "enrolls"
    FACE_PROFILES ||--o{ BIOMETRIC_CAPTURES : "validates"
    FACE_PROFILES ||--o{ BIOMETRIC_REENROLLMENT_GRANTS : "receives"
    USERS ||--o{ WORK_SHIFTS : "assigned_to"
    SHIFT_TEMPLATES ||--o{ WORK_SHIFTS : "instantiates"
    WORK_SHIFTS ||--o| ATTENDANCE_SESSIONS : "tracked_by"
    ATTENDANCE_SESSIONS ||--o{ ATTENDANCE_EVENTS : "records"
    ATTENDANCE_SESSIONS o|--o{ ATTENDANCE_CORRECTIONS : "corrected_by"
    WORK_SHIFTS o|--o{ ATTENDANCE_CORRECTIONS : "referenced_by"
    USERS ||--o{ HR_REQUESTS : "submits"
    HR_REQUESTS ||--o{ APPROVAL_LOGS : "audited_by"
    ORGANIZATIONS ||--o{ PAYROLL_RUNS : "executes"
    PAYROLL_RUNS ||--o{ PAYSLIPS : "generates"
    PAY_POLICIES ||--o{ PAYROLL_ASSIGNMENTS : "applies during"
    USERS ||--o{ PAYROLL_ASSIGNMENTS : "assigned"
    PAYSLIPS ||--|{ PAYROLL_LOCKED_DAYS : "reserves"
    PAYSLIPS ||--o{ TIMESHEETS : "freezes"
    WORK_SHIFTS ||--o{ TIMESHEETS : "split by local day"
    PAYSLIPS ||--o{ PAYROLL_LINES : "itemizes"
    USERS ||--o{ PAYROLL_RECEIPTS : "submitted"
    USERS ||--o{ PAYSLIPS : "receives"
```

---

## 2. Quy Ước Thiết Kế Bảng Chuẩn (`database-architect` & `00-CORE`)
1. **Primary Key:** `UUID` (UUIDv7 sinh từ tầng Application để thân thiện B-Tree index và hỗ trợ offline `clientSessionId` / `eventId`).
2. **Timestamps:** Toàn bộ dùng `TIMESTAMPTZ` (UTC trên DB, quy đổi theo `organizations.timezone`, mặc định `Asia/Ho_Chi_Minh`) → giải quyết triệt để **ca đêm qua 00:00**.
3. **Concurrency Control:** Các bảng có tranh chấp cập nhật (`work_shifts`, `attendance_sessions`, `hr_requests`, `payroll_runs`) bắt buộc có cột `version BIGINT NOT NULL DEFAULT 0` (Optimistic Locking).
4. **Idempotency:** Bảng `attendance_events` có ràng buộc `UNIQUE (tenant_id, event_id)` để chống double-insert khi `SyncWorker` retry.
5. **Immutable Audit Trail:** Bảng `audit_logs` chỉ cho phép `INSERT` (không có cột `updated_at`, thu hồi quyền `UPDATE`/`DELETE` ở DB role ứng dụng).
6. **Zero-Downtime Migrations:** Mọi migration Flyway chỉ dùng thao tác additive (Expand-and-Contract); thêm index lớn phải dùng `CREATE INDEX CONCURRENTLY`.

---

## 3. Danh Sách Bảng Cốt Lõi Theo 7 Modules
* **`identity_tenant`:** `organizations` (`org_type`: `OFFICE` | `CAFE` | `HYBRID`), `branches` (`latitude`, `longitude`, `geofence_radius_meters`, `emergency_gps_only_mode`), `branch_wifi_aps` (`bssid`, `ssid`), `users` (`role`, `employment_type`: `MONTHLY_FIXED` | `HOURLY_SHIFT`, `default_branch_id`), `user_devices` (`device_id`, `status`: `ACTIVE` | `REVOKED`), `refresh_tokens`.
* **`biometrics`** sở hữu `face_profiles` (duy nhất theo tenant và người dùng, `encrypted_embedding`, `encryption_key_id`, `model_version`, `revision`, `status`), `biometric_captures` (mã yêu cầu, mã lượt quét, hash chữ ký và kết quả; không chứa vector), `biometric_reenrollment_grants` (quyết định phê duyệt, phiên bản hồ sơ, thời điểm dùng quyền).
* **`scheduling`:** `shift_templates` (`start_time`, `end_time`, `crosses_midnight`, `break_policy`: `NONE` | `FIXED_WINDOW` | `FLEXIBLE_DURATION`, `break_start_time`, `break_end_time`, `max_break_minutes`, `heartbeat_enabled`, `heartbeat_interval_minutes`), `work_shifts` (`scheduled_start_at`, `scheduled_end_at`, `status`, `version`), `shift_swaps`.
* **`attendance`** sở hữu `attendance_sessions` (lưu thời gian ca theo lịch lúc check-in, chi nhánh phiên, thời điểm tự đóng, trạng thái và `version`), `attendance_events` (biên nhận theo `event_id`, dấu vết của yêu cầu, trạng thái trả về, kết quả đồng bộ và lý do `TEMP_OUT` trong `evidence_json`), `attendance_corrections` (tham chiếu ca, phiên nếu có, giờ đề nghị, lý do, mã ảnh nếu có và `version`).
* **`requests_approvals`:** `hr_requests` (`request_type`: `LEAVE` | `OVERTIME` | `SHIFT_SWAP` | `CORRECTION`, `status`, `version`), `approval_logs`.
* **`payroll`** theo [V7](../backend/src/main/resources/db/migration/V7__payroll.sql). Chính sách có version và phân công hiệu lực theo ngày. Một payroll_run (DRAFT, LOCKED hoặc PAID) có nhiều payslips với kỳ riêng. Khóa chính payroll_locked_days gồm tenant_id, user_id, work_date, kể cả ngày nghỉ. Mỗi timesheet lưu ngày, ca, chi nhánh và tham chiếu phiếu. Dòng tiền, chi tiết công, chính sách và biên nhận dùng sealed (AES-256-GCM, khóa ngoài DB). Cột tiền V1 bằng 0 cho bản ghi mã hóa. V7 không tự mã hóa hoặc chuyển đổi dữ liệu tài chính cũ. Cần đối soát dữ liệu cũ và xác minh mã hóa bản sao lưu trước vận hành. Biên nhận gắn tenant, actor, thao tác và khóa UUID. Xóa theo lô tối đa 500 sau hạn retry đã thống nhất, không xóa khóa ngày.
* **`audit_notifications`:** `audit_logs` (`actor_id`, `action`, `resource_type`, `resource_id`, `result`, `context_json`, `created_at`), `notifications`.

DDL xem tại [V1__init_schema.sql](../backend/src/main/resources/db/migration/V1__init_schema.sql), [V4 sinh trắc](../backend/src/main/resources/db/migration/V4__biometrics_profile_and_capture_receipts.sql) và [V5 chấm công](../backend/src/main/resources/db/migration/V5__attendance_biometric_sync.sql).
