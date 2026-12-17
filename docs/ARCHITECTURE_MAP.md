# ARCHITECTURE & WORKFLOW MAP — SmartAttendance v2 — Công Ty & Quán Cafe

> **Summary:** Nền tảng chấm công thông minh, quản lý ca làm việc & vận hành chuỗi đa tổ chức, đa chi nhánh (Multi-Tenant, Multi-Branch) phục vụ đồng thời Công ty/SME (Full-time lương tháng, nghỉ trưa cố định) và Chuỗi Quán Cafe (Part-time ca gãy 2 khung giờ lương giờ, 6 mẫu ca, ca đêm qua 00:00, BLLĐ 2019, mã mời 1h, sổ doanh thu OPEN/LOCKED & Labor Cost %), gồm App Android Offline-First (SFace ONNX + Role-Based Admin Hub cho đủ 6 vai trò) và Backend Spring Boot 3 Modular Monolith (8 modules, 38 bảng Flyway V1–V9).  
> **Complexity Level:** Level 2 · **Risk Gateways:** Financial, PII & Biometrics Security (Bảng lương Payslip BLLĐ 2019 mã hóa AES-256-GCM, Sổ doanh thu chuỗi CAFE khóa cứng, Face Embedding 1:1 BYTEA + chữ ký EC P-256, GPS, JWT/Refresh Token Rotation & Reuse Detection, Multi-Tenant Isolation, Audit Log 6 trường bất biến bằng DB trigger, Zero-Trash Data), Offline-First & Anti-Spoofing Integrity (Room DB + QueueCipher + FIFO Queue + clientSessionId + hạn đồng bộ 24h + Dead-Letter Alert, Fake GPS 4 tầng, Wi-Fi BSSID đa chi nhánh, Device Binding 1:1, SFace ONNX 128-d), Peak-Hour Concurrency (Chống double check-in 08:00 & chuyển ca quán cafe, Idempotency-Key UUID, Optimistic Locking version cho work_shifts, attendance_sessions, hr_requests, payroll_runs và sổ doanh thu)  
> **Interactive View:** Mở [architecture-blueprint.html](./architecture-blueprint.html) trên trình duyệt (Zoom/Pan/Fullscreen/ERD Filter/Light-Dark).  
> **Chỉnh sửa & Đồng bộ:** Sửa [project-blueprint.json](./project-blueprint.json) rồi chạy lại `bootstrap.py --sync`.

---

## 0. System Context (C4 Level 1 — Bức Tranh Tổng Quan)
```mermaid
flowchart LR
  subgraph Users["👥 Người Dùng"]
    Employee["Nhân viên (Công ty & Quán Cafe)"]
    Manager["Quản lý chi nhánh (Branch ABAC)"]
    Executive["OWNER / ADMIN / HR / Kế toán"]
  end
  App(["📱 Hệ Thống SmartAttendance v2"])
  subgraph Ext["🌐 Hệ Thống & Thiết Bị Kết Nối"]
    Sensors["GPS 4 Tầng, Wi-Fi BSSID, MLKit & SFace ONNX"]
    Push["Trung tâm Thông báo & Push (FCM)"]
  end
  Employee -- "Tham gia bằng mã mời 1h, chấm công 3 yếu tố, đổi ca, giải trình 48h & xem lương (Android)" --> App
  Manager -- "Ghim GPS/Wi-Fi, tạo mã mời, xếp ca gãy, duyệt đơn/vắng mặt, nhập doanh thu OPEN & xem Live Presence (Android)" --> App
  Executive -- "Onboarding chuỗi, phân quyền 6 vai trò, chốt lương 2 chế độ (LOCKED->PAID), sổ doanh thu & Labor Cost % (Android Admin Hub)" --> App
  App -- "Trích vector SFace 128-d, ký EC P-256, kiểm tra Liveness & Anti-Mock GPS (Offline-First)" --> Sensors
  App -- "Gửi cảnh báo quên check-out (tăng cấp 1 bậc), vượt vùng GPS, chậm chốt doanh thu 3d/7d & phiếu lương" --> Push
```

## 1. Runtime & Deployment Topology (C4 Level 2 — Trust Zones & Sync/Async)
> App Android Offline-First (Room DB + QueueCipher + SyncWorker + SFace ONNX + Role-Based Admin Hub cho đủ 6 vai trò) giao tiếp REST API v1 với Spring Boot 3 Modular Monolith (:8080, 8 modules + tầng integration/ khóa 15 luật ArchUnit), lưu trữ PostgreSQL 16 (Flyway V1–V9, 38 bảng) và Redis 7 qua Docker Compose.
```mermaid
flowchart LR
  subgraph Clients["🌍 Client Devices (Public)"]
    AndroidApp["Android Native App + Role-Based Admin Hub<br/><i>Java 17 + ViewBinding + Room DB + SFace ONNX</i>"]
  end
  subgraph DeviceEdge["🛡️ On-Device Encrypted Storage & Sensors"]
    RoomQueue(["Room DB + QueueCipher + SyncWorker<br/><i>SQLite + AES-GCM + WorkManager (24h window)</i>"])
    HwSensors[["GPS 4-Layer / BSSID / MLKit + SFace<br/><i>Android Keystore EC P-256 + ONNX Runtime</i>"]]
  end
  subgraph AppNet["⚙️ Backend Network (Docker Compose)"]
    SpringAPI["Spring Boot 3 Modular Monolith (:8080)<br/><i>Java 17 + 8 Modules + integration/ + ArchUnit + Flyway V1–V9</i>"]
  end
  subgraph DataLayer["🗄️ Private Data Layer (Docker)"]
    PostgresDB[("PostgreSQL 16 Multi-Tenant (:5432)<br/><i>Flyway V1–V9 (38 tables + immutable triggers)</i>")]
    RedisCache[("Redis Cache & Rate-Limit (:6379)<br/><i>Redis 7 Alpine</i>")]
  end
  subgraph ExternalSvc["☁️ External Services"]
    FCMNode[["Firebase Cloud Messaging<br/><i>HTTPS Push & Deduplicated Notices</i>"]]
  end
  AndroidApp -- "3-Factor + SFace 128-d + EC P-256 Sign" --> HwSensors
  AndroidApp -. "Encrypted FIFO Queue (offline/5xx) [async]" .-> RoomQueue
  RoomQueue -. "SyncWorker Backoff + eventId (<=24h) [async]" .-> SpringAPI
  AndroidApp -- "REST /api/v1 + JWT + X-Device-Id" --> SpringAPI
  SpringAPI -- "ACID SQL + Optimistic Lock + AES-GCM" --> PostgresDB
  SpringAPI -- "Presence / Rate-Limit" --> RedisCache
  SpringAPI -. "Push Alerts, Escalation & Payslips [async]" .-> FCMNode
```

## 2. System Architecture & Module Boundaries
```mermaid
flowchart LR
  Client["Client / Entrypoints"] --> Gateway["API / Auth & Validation Boundary"]
  Gateway --> identity_tenant["Định Danh, Tổ Chức, Chi Nhánh & Mã Mời<br/>Onboarding OFFICE/CAFE/HYBRID (kèm seedDemoData CAFE), đa chi nhánh GPS/Wi-Fi/closing_time, 6 vai trò RBAC + Branch ABAC, Device Binding 1:1 (EC P-256 SPKI), JWT Rotation + Reuse Detection, mã mời chi nhánh 1h & khóa 1 chi nhánh"]
  identity_tenant --> identity_tenant_db[("DB Tổ Chức, Thiết Bị & Mã Mời")]
  Gateway --> biometrics["Sinh Trắc Khuôn Mặt 1:1 (SFace + EC P-256)<br/>Đăng ký & thay mẫu khuôn mặt gốc mã hóa AES-256-GCM (kèm keyring version), xác minh chữ ký EC P-256 + cosine >= 0.85 trên server, biên nhận chống replay capture_id và quyền đăng ký lại dùng 1 lần"]
  biometrics --> biometrics_db[("DB Vector & Biên Nhận Sinh Trắc")]
  Gateway --> scheduling["Xếp Ca, Ca Gãy 2 Khung & Đổi Ca<br/>Mẫu ca 6 shift_pattern (kèm BreakPolicy, dung sai đi muộn/về sớm, heartbeat), xếp ca hàng loạt & ca gãy 2 khung (split_group_id), chống chồng ca + Clopening Guard, đề xuất ứng viên đổi ca & shift_swaps"]
  scheduling --> scheduling_db[("DB Lịch Ca & Đổi Ca")]
  Gateway --> attendance["Chấm Công, Hiện Diện & Giải Trình 48h<br/>Check-in/out/Temp-In 3 yếu tố (idempotent eventId + clientSessionId, hạn bù 24h), tự đóng ca & check-out muộn trong hạn (TC-010), cảnh báo vượt vùng 2-heartbeat liên tiếp, xác minh vắng mặt có duyệt và giải trình 48h/quá hạn kèm nhiều bằng chứng"]
  attendance --> attendance_db[("DB Phiên, Cảnh Báo & Giải Trình")]
  Gateway --> requests_approvals["Đơn Từ, Phê Duyệt RBAC & Đối Soát Chéo<br/>Quản lý 8 loại đơn (LEAVE, OVERTIME, SHIFT_SWAP, CORRECTION, RESIGNATION, FACE_REENROLLMENT, LATE_CHECKOUT_REVIEW, LOCKED_PERIOD_ADJUSTMENT), bằng chứng đính kèm, duyệt chống tranh chấp (@Version) và bắn cảnh báo đối soát sửa công thủ công tới Kế toán/Chủ"]
  requests_approvals --> requests_approvals_db[("DB Đơn Từ, Duyệt & Bằng Chứng")]
  Gateway --> payroll["Bảng Công & Tính Lương 2 Chế Độ (AES-GCM)<br/>Chính sách lương phiên bản theo hiệu lực ngày (MONTHLY_FIXED / HOURLY_SHIFT, BLLĐ 2019: đêm +30%, OT 150%/200%/300%/390%), chốt kỳ ACID có Idempotency-Key, khóa ngày chống tính trùng (payroll_locked_days) và mã hóa AES-256-GCM toàn bộ dữ liệu tiền tệ"]
  payroll --> payroll_db[("DB Công & Lương Mã Hóa")]
  Gateway --> audit_notifications["Kiểm Toán Bất Biến & Thông Báo Chống Trùng<br/>Nhật ký kiểm toán 6 trường chỉ-INSERT (khóa bằng trigger PostgreSQL trg_audit_logs_immutable + tự ẩn PII/secret) và trung tâm thông báo có dedupe_key, tăng cấp quên check-out 1 bậc"]
  audit_notifications --> audit_notifications_db[("DB Kiểm Toán & Thông Báo")]
  Gateway --> cafe_revenue["Doanh Thu Chuỗi Cafe & Labor Cost % (V9)<br/>Sổ doanh thu ngày OPEN -> LOCKED, chặn sửa bản ghi khóa & lưu vết BLOCKED_EDIT_LOCKED bất biến (DB trigger), quy trình Kế toán xin sửa kèm lý do -> OWNER/ADMIN duyệt, cảnh báo chậm chốt 3d/7d và báo cáo tổng hợp Labor Cost % nối PayrollQueryPort"]
  cafe_revenue --> cafe_revenue_db[("DB Doanh Thu & Lịch Sử Bất Biến")]
  biometrics -. "via contracts/" .-> identity_tenant
  scheduling -. "via contracts/" .-> identity_tenant
  attendance -. "via contracts/" .-> identity_tenant
  attendance -. "via contracts/" .-> biometrics
  attendance -. "via contracts/" .-> scheduling
  requests_approvals -. "via contracts/" .-> identity_tenant
  requests_approvals -. "via contracts/" .-> scheduling
  requests_approvals -. "via contracts/" .-> attendance
  payroll -. "via contracts/" .-> identity_tenant
  payroll -. "via contracts/" .-> attendance
  payroll -. "via contracts/" .-> requests_approvals
  audit_notifications -. "via contracts/" .-> identity_tenant
  cafe_revenue -. "via contracts/" .-> identity_tenant
  cafe_revenue -. "via contracts/" .-> payroll
  cafe_revenue -. "via contracts/" .-> audit_notifications
```

| Module | Vai Trò Nghiệp Vụ | Contract (Điểm Giao Tiếp) | Nơi Lưu Dữ Liệu |
| :--- | :--- | :--- | :--- |
| **Định Danh, Tổ Chức, Chi Nhánh & Mã Mời** (`identity_tenant`) | Onboarding OFFICE/CAFE/HYBRID (kèm seedDemoData CAFE), đa chi nhánh GPS/Wi-Fi/closing_time, 6 vai trò RBAC + Branch ABAC, Device Binding 1:1 (EC P-256 SPKI), JWT Rotation + Reuse Detection, mã mời chi nhánh 1h & khóa 1 chi nhánh | `modules/identity_tenant/contracts/TenantIdentityPort.java` | organizations, branches, branch_wifi_aps, users, user_devices, refresh_tokens, branch_invites, member_join_logs |
| **Sinh Trắc Khuôn Mặt 1:1 (SFace + EC P-256)** (`biometrics`) | Đăng ký & thay mẫu khuôn mặt gốc mã hóa AES-256-GCM (kèm keyring version), xác minh chữ ký EC P-256 + cosine >= 0.85 trên server, biên nhận chống replay capture_id và quyền đăng ký lại dùng 1 lần | `modules/biometrics/contracts/BiometricVerificationPort.java` | face_profiles, biometric_captures, biometric_reenrollment_grants |
| **Xếp Ca, Ca Gãy 2 Khung & Đổi Ca** (`scheduling`) | Mẫu ca 6 shift_pattern (kèm BreakPolicy, dung sai đi muộn/về sớm, heartbeat), xếp ca hàng loạt & ca gãy 2 khung (split_group_id), chống chồng ca + Clopening Guard, đề xuất ứng viên đổi ca & shift_swaps | `modules/scheduling/contracts/ShiftSchedulePort.java` | shift_templates, work_shifts, shift_swaps |
| **Chấm Công, Hiện Diện & Giải Trình 48h** (`attendance`) | Check-in/out/Temp-In 3 yếu tố (idempotent eventId + clientSessionId, hạn bù 24h), tự đóng ca & check-out muộn trong hạn (TC-010), cảnh báo vượt vùng 2-heartbeat liên tiếp, xác minh vắng mặt có duyệt và giải trình 48h/quá hạn kèm nhiều bằng chứng | `modules/attendance/contracts/AttendanceQueryPort.java` | attendance_sessions, attendance_events, attendance_corrections, attendance_correction_evidence, attendance_geofence_alerts, attendance_verified_intervals, attendance_absence_confirmations, attendance_correction_notices |
| **Đơn Từ, Phê Duyệt RBAC & Đối Soát Chéo** (`requests_approvals`) | Quản lý 8 loại đơn (LEAVE, OVERTIME, SHIFT_SWAP, CORRECTION, RESIGNATION, FACE_REENROLLMENT, LATE_CHECKOUT_REVIEW, LOCKED_PERIOD_ADJUSTMENT), bằng chứng đính kèm, duyệt chống tranh chấp (@Version) và bắn cảnh báo đối soát sửa công thủ công tới Kế toán/Chủ | `modules/requests_approvals/contracts/RequestApprovalPort.java` | hr_requests, approval_logs, evidence_attachments |
| **Bảng Công & Tính Lương 2 Chế Độ (AES-GCM)** (`payroll`) | Chính sách lương phiên bản theo hiệu lực ngày (MONTHLY_FIXED / HOURLY_SHIFT, BLLĐ 2019: đêm +30%, OT 150%/200%/300%/390%), chốt kỳ ACID có Idempotency-Key, khóa ngày chống tính trùng (payroll_locked_days) và mã hóa AES-256-GCM toàn bộ dữ liệu tiền tệ | `modules/payroll/contracts/PayrollQueryPort.java` | pay_policies, payroll_assignments, payroll_runs, payslips, payroll_locked_days, timesheets, payroll_lines, payroll_receipts |
| **Kiểm Toán Bất Biến & Thông Báo Chống Trùng** (`audit_notifications`) | Nhật ký kiểm toán 6 trường chỉ-INSERT (khóa bằng trigger PostgreSQL trg_audit_logs_immutable + tự ẩn PII/secret) và trung tâm thông báo có dedupe_key, tăng cấp quên check-out 1 bậc | `modules/audit_notifications/contracts/AuditNotificationPort.java` | audit_logs (immutable trigger), notifications (dedupe_key) |
| **Doanh Thu Chuỗi Cafe & Labor Cost % (V9)** (`cafe_revenue`) | Sổ doanh thu ngày OPEN -> LOCKED, chặn sửa bản ghi khóa & lưu vết BLOCKED_EDIT_LOCKED bất biến (DB trigger), quy trình Kế toán xin sửa kèm lý do -> OWNER/ADMIN duyệt, cảnh báo chậm chốt 3d/7d và báo cáo tổng hợp Labor Cost % nối PayrollQueryPort | `modules/cafe_revenue/internal/presentation/CafeRevenueController.java (REST /api/v1/revenues)` | branch_daily_revenues, revenue_change_logs (immutable trigger), revenue_edit_requests |

### 2.1. Cấu Trúc Thư Mục Mục Tiêu
```text
smart-attendence-v2/
├── backend/                             # Java 17 + Spring Boot 3 Modular Monolith (135 tests pass)
│   ├── src/main/java/com/smartattendance/
│   │   ├── modules/
│   │   │   ├── identity_tenant/         # Auth JWT, Branches, Users, Device Binding, 1h Invites (V8/V9)
│   │   │   ├── biometrics/              # SFace 128-d Cosine >= 0.85, EC P-256, AES-GCM Keyring (V4)
│   │   │   ├── scheduling/              # 6 Shift Patterns, Bulk & Split Roster, Shift Swaps (V8/V9)
│   │   │   ├── attendance/              # 3-Factor, Auto-Close 24h, Geofence Alerts, 48h Corrections (V5/V6)
│   │   │   ├── requests_approvals/      # 8 Request Types, Optimistic Lock, Evidence, Cross-Check (V8)
│   │   │   ├── payroll/                 # Dual-Mode BLLĐ 2019, Locked Days, AES-256-GCM Sealed (V7)
│   │   │   ├── audit_notifications/     # Immutable 6-Field Audit Trigger & Dedupe Notices (V8)
│   │   │   └── cafe_revenue/            # Daily Revenue OPEN/LOCKED, Edit Requests, Labor Cost % (V9)
│   │   ├── integration/                 # M2 <-> M3 Contract Adapters, Live Presence & Payroll Reports
│   │   └── shared/                      # JWT SecurityConfig, GlobalExceptionHandler, TimeOrderedUuid, PayloadLimit
│   └── src/main/resources/db/migration/ # Flyway V1..V9 (38 PostgreSQL 16 tables + immutable triggers)
├── mobile/                              # Android Native (Java 17 + Room + QueueCipher + SFace ONNX + Admin Hub)
│   └── app/src/main/java/.../features/  # auth, shifts, attendance, profile, admin (14 Admin Hub classes)
├── infra/docker-compose.yml             # postgres:16, redis:7, adminer, backend(:8080)
├── .github/workflows/m3-backend.yml     # CI PostgreSQL 16 + Testcontainers + OpenAPI/ArchUnit Gate
├── design-system/                       # smartattendance-mobile design previews
└── docs/                                # project-blueprint.json, ARCHITECTURE_MAP.md, schema.dbml, ADRs, tracking
```

## 3. Database Design & Logical ERD
> **Engine:** PostgreSQL 16 (Flyway V1–V9) · **Isolation:** Shared Database, Shared Schema với bắt buộc tenant_id UUID NOT NULL + Composite Unique/FK (tenant_id, id) + Composite Index (tenant_id, ...) trên mọi bảng nghiệp vụ · **DBML:** [schema.dbml](./schema.dbml)
> 38 bảng thực tế từ Flyway V1–V9 trải đều trên 8 bounded modules (19 bảng V1–V3 + 19 bảng V4–V9). Dùng UUIDv7, TIMESTAMPTZ (giải quyết ca đêm qua 00:00), NUMERIC(14,2)/NUMERIC(16,2) & BYTEA sealed AES-256-GCM cho tài chính/sinh trắc, version BIGINT cho Optimistic Locking, UNIQUE (tenant_id, event_id) cho Offline Idempotency và PostgreSQL Trigger khóa bất biến cho audit_logs & revenue_change_logs.
```mermaid
erDiagram
  ORGANIZATIONS {
    uuid id PK
    varchar_150 name
    varchar_20 org_type "OFFICE | CAFE | HYBRID"
    varchar_50 timezone "Asia/Ho_Chi_Minh"
    timestamptz created_at
    timestamptz updated_at
  }
  BRANCHES {
    uuid id PK
    uuid tenant_id FK
    varchar_150 name
    varchar_20 branch_type "OFFICE | CAFE (V3)"
    double_precision latitude
    double_precision longitude
    integer geofence_radius_meters "1..5000m (V8)"
    boolean emergency_gps_only_mode
    time closing_time "Giờ đóng cửa CAFE (V9)"
    integer max_temp_out_count "Số lần TEMP_OUT tối đa/ca (V11)"
    integer max_temp_out_minutes "Số phút TEMP_OUT tối đa/lượt (V11)"
  }
  BRANCH_WIFI_APS {
    uuid id PK
    uuid tenant_id FK
    uuid branch_id FK
    varchar_128 ssid
    varchar_32 bssid
    boolean active
  }
  USERS {
    uuid id PK
    uuid tenant_id FK
    uuid default_branch_id FK
    varchar_50 employee_code
    varchar_150 full_name "PII"
    varchar_150 email "PII"
    varchar_255 password_hash
    varchar_30 role "OWNER|ADMIN|HR|ACCOUNTANT|MANAGER|EMPLOYEE"
    varchar_20 employment_type "MONTHLY_FIXED|HOURLY_SHIFT"
    boolean active
    boolean branch_locked "Khóa 1 chi nhánh CAFE (V9)"
    varchar_20 join_status "APPROVED|PENDING_APPROVAL|REJECTED (V9)"
    numeric_14_2 hourly_rate "MONEY | Mức lương giờ hiển thị read-only (V9)"
    varchar_100 job_title "Barista / Thu ngân / Phục vụ (V9)"
  }
  USER_DEVICES {
    uuid id PK
    uuid tenant_id FK
    uuid user_id FK
    varchar_128 device_id
    text public_key_spki "EC P-256 SPKI (V8)"
    varchar_20 status "ACTIVE | REVOKED"
    timestamptz bound_at
    timestamptz revoked_at
  }
  REFRESH_TOKENS {
    uuid id PK
    uuid tenant_id FK
    uuid user_id FK
    varchar_255 token_hash UK
    timestamptz expires_at
    boolean revoked
  }
  BRANCH_INVITES {
    uuid id PK
    uuid tenant_id FK
    uuid branch_id FK
    varchar_24 code UK
    uuid created_by FK
    boolean requires_approval
    timestamptz expires_at "Hạn cứng 60 phút"
    varchar_20 status "ACTIVE | EXPIRED | REVOKED"
    timestamptz created_at
  }
  MEMBER_JOIN_LOGS {
    uuid id PK
    uuid tenant_id FK
    uuid user_id FK
    uuid branch_id FK
    varchar_24 invite_code
    uuid invited_by FK
    uuid approved_by FK
    varchar_20 status "PENDING|APPROVED|REJECTED|UNLINKED"
    timestamptz joined_at
    timestamptz unlinked_at
    text reason
  }
  FACE_PROFILES {
    uuid id PK
    uuid tenant_id
    uuid user_id "Logical ref -> users.id"
    bytea encrypted_embedding "PII | AES-256-GCM BYTEA"
    varchar_40 encryption_key_id "Keyring ID (V4)"
    varchar_50 model_version "sface-2021dec-mlkit5-v1"
    bigint revision "Profile version (V4)"
    varchar_20 status "ACTIVE | REVOKED"
    timestamptz enrolled_at
  }
  BIOMETRIC_CAPTURES {
    uuid tenant_id PK
    uuid user_id PK
    varchar_20 operation PK "ENROLL|CHECK_IN|CHECK_OUT|TEMP_OUT|TEMP_IN"
    uuid request_id PK
    uuid capture_id "Anti-replay unique per user"
    uuid device_id
    bytea proof_digest "32-byte digest"
    uuid profile_id
    varchar_50 model_version
    timestamptz enrolled_at
  }
  BIOMETRIC_REENROLLMENT_GRANTS {
    uuid tenant_id PK
    uuid approval_id PK
    uuid user_id
    uuid approver_id "user_id <> approver_id"
    bigint profile_revision
    timestamptz approved_at
    timestamptz consumed_at
  }
  SHIFT_TEMPLATES {
    uuid id PK
    uuid tenant_id
    uuid branch_id "Logical ref -> branches.id (V8)"
    varchar_20 branch_type "OFFICE | CAFE (V8)"
    varchar_120 name
    varchar_30 shift_pattern "FIXED|ROTATING|SPLIT_SHIFT|MINI_SHIFT|OPEN_SHIFT|FLEXTIME"
    time start_time
    time end_time
    boolean crosses_midnight
    varchar_30 break_policy "NONE|FIXED_WINDOW|FLEXIBLE_DURATION"
    integer min_rest_minutes_between_shifts
    integer late_grace_minutes "Dung sai đi muộn (V8)"
    integer early_leave_grace_minutes "Dung sai về sớm (V8)"
    integer max_temp_out_minutes "Giới hạn ra ngoài (V8)"
    integer required_work_minutes "Số phút đủ ca FLEXTIME (V8)"
  }
  WORK_SHIFTS {
    uuid id PK
    uuid tenant_id
    uuid branch_id "Logical ref -> branches.id"
    uuid user_id "Logical ref -> users.id"
    uuid shift_template_id FK
    uuid split_group_id "Nhóm 2 khung ca gãy (V9)"
    timestamptz scheduled_start_at
    timestamptz scheduled_end_at
    varchar_20 status "SCHEDULED|ACTIVE|COMPLETED|MISSED|CANCELLED"
    bigint version "Optimistic Lock"
  }
  SHIFT_SWAPS {
    uuid id PK
    uuid tenant_id
    uuid work_shift_id FK
    uuid requester_id "Logical ref -> users.id"
    uuid target_user_id "target_user_id <> requester_id"
    text reason
    varchar_20 status "PENDING|APPROVED|REJECTED|CANCELLED"
    bigint version "Optimistic Lock"
    timestamptz created_at
  }
  ATTENDANCE_SESSIONS {
    uuid id PK
    uuid tenant_id
    uuid client_session_id "Offline anchor"
    uuid work_shift_id "Logical ref -> work_shifts.id"
    uuid branch_id "Logical ref -> branches.id"
    uuid user_id "Logical ref -> users.id"
    varchar_30 status "PRESENT|ON_BREAK|TEMPORARILY_AWAY|OUT_OF_BOUNDS|CHECKED_OUT|PENDING_CORRECTION"
    timestamptz scheduled_start_at "Snapshot ca lúc check-in (V5)"
    timestamptz scheduled_end_at "Snapshot ca lúc check-in (V5)"
    varchar_30 break_policy "Snapshot BreakPolicy (V5)"
    timestamptz check_in_at
    timestamptz check_out_at
    timestamptz auto_closed_at "Thời điểm tự đóng ca (V5)"
    integer worked_minutes
    integer late_grace_minutes "Policy snapshot (V6)"
    integer early_leave_grace_minutes "Policy snapshot (V6)"
    bigint version "Optimistic Lock"
  }
  ATTENDANCE_EVENTS {
    uuid id PK
    uuid tenant_id
    uuid session_id FK
    uuid event_id "Idempotency key"
    varchar_30 event_type
    uuid device_id "Thiết bị thực hiện (V5)"
    timestamptz client_timestamp
    timestamptz server_received_at
    integer clock_skew_seconds
    bytea request_fingerprint "SHA-256 chống replay sai payload (V5)"
    varchar_20 outcome "ACCEPTED|CHECKED_OUT|PENDING_REVIEW (V5)"
    jsonb evidence_json "PII | GPS/Wi-Fi/Lý do TEMP_OUT (không chứa ảnh/vector)"
  }
  ATTENDANCE_CORRECTIONS {
    uuid id PK
    uuid tenant_id
    uuid session_id FK
    uuid work_shift_id "Logical ref -> work_shifts.id (V5)"
    uuid branch_id "Logical ref -> branches.id (V5)"
    uuid user_id "Logical ref -> users.id"
    uuid request_id "Idempotency-Key (V5)"
    varchar_24 reason_kind "EXPIRED_OFFLINE_SYNC|LOST_PREVIOUS_DEVICE|OTHER (V5)"
    timestamptz requested_check_in
    timestamptz requested_check_out
    timestamptz supplied_check_in "Mốc bổ sung trên cùng đơn (V6)"
    timestamptz supplied_check_out "Mốc bổ sung trên cùng đơn (V6)"
    text late_submission_reason "Lý do nộp sau 48h (V6)"
    varchar_20 status "PENDING|APPROVED|REJECTED"
    bigint version
  }
  ATTENDANCE_CORRECTION_EVIDENCE {
    uuid tenant_id PK
    uuid correction_id PK,FK
    uuid evidence_id PK "Logical ref -> evidence_attachments.id"
  }
  ATTENDANCE_GEOFENCE_ALERTS {
    uuid tenant_id PK
    uuid id PK
    uuid session_id FK
    timestamptz started_at
    timestamptz last_outside_at
    bigint signal_count
    timestamptz ended_at
  }
  ATTENDANCE_VERIFIED_INTERVALS {
    uuid tenant_id PK
    uuid decision_id PK
    uuid alert_id FK
    uuid session_id FK
    uuid approver_id "Logical ref -> users.id"
    timestamptz started_at
    timestamptz ended_at
    boolean forwarded "Chuyển kỳ khóa nếu đã chốt lương"
  }
  ATTENDANCE_ABSENCE_CONFIRMATIONS {
    uuid tenant_id PK
    uuid work_shift_id PK "Logical ref -> work_shifts.id"
    uuid user_id PK "Logical ref -> users.id"
    uuid branch_id
    uuid decision_id
    uuid approver_id
    timestamptz confirmed_at
  }
  ATTENDANCE_CORRECTION_NOTICES {
    uuid tenant_id PK
    uuid user_id PK
    uuid work_shift_id PK
    timestamptz first_visible_at
  }
  HR_REQUESTS {
    uuid id PK
    uuid tenant_id
    uuid user_id "Logical ref -> users.id"
    varchar_30 request_type "8 loại đơn (V8)"
    uuid external_ref_id "Tham chiếu shift_swap/correction (V8)"
    varchar_160 dedupe_key "Chống tạo trùng (V8)"
    jsonb payload_json
    varchar_20 status "PENDING|APPROVED|REJECTED|CANCELLED"
    bigint version "expectedVersion chống race"
    timestamptz created_at
  }
  APPROVAL_LOGS {
    uuid id PK
    uuid tenant_id
    uuid request_id FK
    uuid approver_id "Logical ref -> users.id"
    varchar_20 decision "APPROVED | REJECTED"
    text comment
    timestamptz decided_at
  }
  EVIDENCE_ATTACHMENTS {
    uuid id PK
    uuid tenant_id
    uuid user_id "Logical ref -> users.id"
    varchar_20 media_type "PHOTO | DOCUMENT"
    varchar_200 file_name
    timestamptz created_at
  }
  PAY_POLICIES {
    uuid id PK
    uuid tenant_id
    varchar_120 name
    varchar_20 employment_type "MONTHLY_FIXED|HOURLY_SHIFT"
    numeric_14_2 base_rate "MONEY | 0 cho bản ghi sealed (V7)"
    varchar_30 rounding_rule "ACTUAL_MINUTES|ROUND_15_MIN|PER_SHIFT_FLAT"
    numeric_4_2 ot_multiplier
    numeric_4_2 night_shift_multiplier
    numeric_4_2 weekend_multiplier
    numeric_4_2 holiday_multiplier
    bigint version "Policy version (V7)"
    bytea sealed "PII | AES-256-GCM encrypted policy (V7)"
  }
  PAYROLL_ASSIGNMENTS {
    uuid tenant_id PK
    uuid user_id PK "Logical ref -> users.id"
    uuid policy_id PK,FK
    date valid_from
    date valid_to
  }
  PAYROLL_RUNS {
    uuid id PK
    uuid tenant_id
    date period_start
    date period_end
    varchar_20 status "DRAFT | LOCKED | PAID"
    bigint version
  }
  PAYSLIPS {
    uuid id PK
    uuid tenant_id
    uuid payroll_run_id FK
    uuid user_id "Logical ref -> users.id"
    date period_start "Kỳ phiếu riêng (V7)"
    date period_end "Kỳ phiếu riêng (V7)"
    integer regular_minutes
    integer ot_minutes
    integer night_minutes
    numeric_14_2 gross_amount "PII | MONEY | 0 khi dùng sealed"
    numeric_14_2 deduction_amount "MONEY"
    numeric_14_2 net_amount "PII | MONEY | 0 khi dùng sealed"
    bytea sealed "PII | AES-256-GCM encrypted payslip (V7)"
    bigint version
  }
  PAYROLL_LOCKED_DAYS {
    uuid tenant_id PK
    uuid user_id PK "Logical ref -> users.id"
    date work_date PK
    uuid slip_id FK
  }
  TIMESHEETS {
    uuid id PK
    uuid tenant_id
    uuid user_id "Logical ref -> users.id"
    uuid slip_id FK
    uuid branch_id "Logical ref -> branches.id"
    uuid shift_id "Logical ref -> work_shifts.id"
    date work_date
    bytea sealed "PII | AES-256-GCM timesheet detail"
    bigint version
  }
  PAYROLL_LINES {
    uuid id PK
    uuid tenant_id
    uuid user_id
    uuid slip_id FK
    bytea sealed "PII | AES-256-GCM payroll line"
    timestamptz created_at
  }
  PAYROLL_RECEIPTS {
    uuid tenant_id PK
    uuid actor_id PK
    text operation PK
    uuid request_key PK
    bytea fingerprint
    bytea sealed "PII"
    timestamptz created_at
  }
  AUDIT_LOGS {
    uuid id PK
    uuid tenant_id
    uuid actor_id
    varchar_80 action
    varchar_80 resource_type
    varchar_100 resource_id
    varchar_20 result "SUCCESS | DENIED | FAILED"
    jsonb context_json "Tự ẩn secret/password/token/embedding"
    timestamptz created_at
  }
  NOTIFICATIONS {
    uuid id PK
    uuid tenant_id
    uuid user_id "Logical ref -> users.id"
    varchar_40 type
    varchar_150 title
    varchar_120 reference_id "V8"
    varchar_160 dedupe_key "Chống gửi trùng (V8)"
    timestamptz read_at
    timestamptz created_at
  }
  BRANCH_DAILY_REVENUES {
    uuid id PK
    uuid tenant_id
    uuid branch_id "Logical ref -> branches.id"
    date revenue_date
    numeric_16_2 total_revenue "MONEY"
    integer order_count
    varchar_20 status "OPEN | LOCKED"
    boolean alert_3d_sent
    boolean alert_7d_sent
    uuid recorded_by "Logical ref -> users.id"
    uuid locked_by
    timestamptz locked_at
    bigint version "Optimistic Lock"
  }
  REVENUE_CHANGE_LOGS {
    uuid id PK
    uuid tenant_id
    uuid revenue_id FK
    varchar_32 action "CREATE|UPDATE_OPEN|LOCK|BLOCKED_EDIT_LOCKED|EDIT_REQUESTED|EDIT_APPROVED|EDIT_REJECTED|ADJUSTMENT"
    numeric_16_2 old_value "MONEY"
    numeric_16_2 new_value "MONEY"
    text reason
    uuid actor_id "Logical ref -> users.id"
    uuid approved_by
    timestamptz created_at
  }
  REVENUE_EDIT_REQUESTS {
    uuid id PK
    uuid tenant_id
    uuid revenue_id FK
    uuid branch_id "Logical ref -> branches.id"
    uuid requested_by "Logical ref -> users.id"
    numeric_16_2 proposed_revenue "MONEY"
    integer proposed_order_count
    text reason
    varchar_20 status "PENDING|APPROVED|REJECTED"
    uuid decided_by
    timestamptz decided_at
    bigint version
  }
  ORGANIZATIONS ||--o{ BRANCHES : "có chi nhánh"
  BRANCHES ||--o{ BRANCH_WIFI_APS : "Wi-Fi BSSID"
  ORGANIZATIONS ||--o{ USERS : "quản lý nhân sự"
  BRANCHES ||--o{ USERS : "chi nhánh mặc định"
  USERS ||--o{ USER_DEVICES : "khóa thiết bị 1:1"
  USERS ||--o{ REFRESH_TOKENS : "token rotation"
  BRANCHES ||--o{ BRANCH_INVITES : "mã mời 1 giờ"
  USERS ||--o{ MEMBER_JOIN_LOGS : "lịch sử gia nhập/hủy"
  FACE_PROFILES ||--o{ BIOMETRIC_CAPTURES : "biên nhận lượt quét"
  FACE_PROFILES ||--o{ BIOMETRIC_REENROLLMENT_GRANTS : "quyền đăng ký lại"
  SHIFT_TEMPLATES ||--o{ WORK_SHIFTS : "khởi tạo ca"
  WORK_SHIFTS ||--o{ SHIFT_SWAPS : "đổi ca"
  ATTENDANCE_SESSIONS ||--o{ ATTENDANCE_EVENTS : "ghi sự kiện"
  ATTENDANCE_SESSIONS ||--o{ ATTENDANCE_CORRECTIONS : "giải trình công"
  ATTENDANCE_CORRECTIONS ||--o{ ATTENDANCE_CORRECTION_EVIDENCE : "nhiều bằng chứng"
  ATTENDANCE_SESSIONS ||--o{ ATTENDANCE_GEOFENCE_ALERTS : "cảnh báo vượt vùng"
  ATTENDANCE_GEOFENCE_ALERTS ||--|| ATTENDANCE_VERIFIED_INTERVALS : "khoảng đã xác minh"
  HR_REQUESTS ||--o{ APPROVAL_LOGS : "lịch sử duyệt"
  PAY_POLICIES ||--o{ PAYROLL_ASSIGNMENTS : "phân công hiệu lực"
  PAYROLL_RUNS ||--o{ PAYSLIPS : "xuất phiếu lương"
  PAYSLIPS ||--o{ PAYROLL_LOCKED_DAYS : "khóa ngày công"
  PAYSLIPS ||--o{ TIMESHEETS : "đóng băng bảng công"
  PAYSLIPS ||--o{ PAYROLL_LINES : "dòng tiền chi tiết"
  BRANCH_DAILY_REVENUES ||--o{ REVENUE_CHANGE_LOGS : "lịch sử bất biến"
  BRANCH_DAILY_REVENUES ||--o{ REVENUE_EDIT_REQUESTS : "xin sửa bản khóa"
  USERS ||..|| FACE_PROFILES : "logical ref (BiometricPort)"
  USERS ||..o{ WORK_SHIFTS : "logical ref (ShiftPort)"
  WORK_SHIFTS ||..|| ATTENDANCE_SESSIONS : "logical ref (AttendancePort)"
  WORK_SHIFTS ||..o{ ATTENDANCE_CORRECTIONS : "logical ref (CorrectionByShift)"
  USERS ||..o{ HR_REQUESTS : "logical ref (RequestPort)"
  USERS ||..o{ PAYSLIPS : "logical ref (PayrollPort)"
  USERS ||..o{ NOTIFICATIONS : "logical ref (AuditNotifyPort)"
  BRANCHES ||..o{ BRANCH_DAILY_REVENUES : "logical ref (TenantIdentityPort)"
```

### 3.1. Data Dictionary, Ownership & Critical Indexes
| Bảng | Module Sở Hữu | Storage / RLS | PII Columns | Indexes Trọng Yếu | Mô Tả |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `organizations` | `identity_tenant` | PostgreSQL | — | — | Tenant gốc (Công ty OFFICE, Chuỗi Cafe CAFE hoặc kết hợp HYBRID) |
| `branches` | `identity_tenant` | PostgreSQL | — | `tenant_id`; `tenant_id,id` (UQ) | Chi nhánh kèm GPS, bán kính geofence <= 5000m (V8), loại OFFICE/CAFE (V3) và giờ đóng cửa closing_time (V9) |
| `branch_wifi_aps` | `identity_tenant` | PostgreSQL | — | `branch_id,bssid` (UQ); `tenant_id,branch_id` | Danh sách Wi-Fi BSSID hợp lệ của từng chi nhánh |
| `users` | `identity_tenant` | PostgreSQL | `full_name`, `email` | `tenant_id,email` (UQ); `tenant_id,employee_code` (UQ); `tenant_id,default_branch_id` | Nhân sự 6 vai trò RBAC, loại hợp đồng lương, khóa 1 chi nhánh branch_locked, join_status, hourly_rate & job_title (V9) |
| `user_devices` | `identity_tenant` | PostgreSQL | — | `tenant_id,user_id` (UQ); `tenant_id,user_id,device_id,status` | Device Binding 1:1 (partial unique 1 ACTIVE/user) kèm khóa công khai EC P-256 SPKI (V8) phục vụ xác thực chữ ký sinh trắc |
| `refresh_tokens` | `identity_tenant` | PostgreSQL | — | `tenant_id,user_id` | Hash Refresh Token phục vụ Token Rotation & phát hiện Reuse Detection (thu hồi toàn bộ phiên khi dùng lại) |
| `branch_invites` | `identity_tenant` | PostgreSQL | — | `tenant_id,branch_id,status,expires_at` | Mã mời gia nhập chi nhánh có hiệu lực cứng 60 phút, truy vết người tạo (V9) |
| `member_join_logs` | `identity_tenant` | PostgreSQL | — | `tenant_id,branch_id,status,joined_at` | Lịch sử gia nhập qua mã mời, người duyệt và lịch sử hủy liên kết chi nhánh kèm lý do bắt buộc (V9) |
| `face_profiles` | `biometrics` | PostgreSQL | `encrypted_embedding` | `tenant_id,user_id` (UQ) | Vector khuôn mặt gốc SFace 128-d mã hóa AES-256-GCM kèm revision & encryption_key_id hỗ trợ xoay khóa (V4) |
| `biometric_captures` | `biometrics` | PostgreSQL | — | `tenant_id,user_id,capture_id` (UQ) | Biên nhận lượt quét sinh trắc (hash chữ ký SHA-256 32 byte, không lưu vector) chống tái sử dụng capture_id (V4) |
| `biometric_reenrollment_grants` | `biometrics` | PostgreSQL | — | `tenant_id,user_id,profile_revision` (UQ) | Quyền đăng ký lại khuôn mặt dùng 1 lần gắn với profile_revision, tiêu thụ cùng transaction khi thay mẫu (V4) |
| `shift_templates` | `scheduling` | PostgreSQL | — | `tenant_id`; `tenant_id,branch_id` | Mẫu ca 6 shift_pattern (V2), gắn phạm vi chi nhánh/branch_type và dung sai đi muộn/về sớm/ra ngoài/giờ tối thiểu (V8) |
| `work_shifts` | `scheduling` | PostgreSQL | — | `tenant_id,user_id,scheduled_start_at`; `tenant_id,branch_id,scheduled_start_at,scheduled_end_at`; `tenant_id,split_group_id` | Lịch ca phân công cụ thể theo chi nhánh & nhân viên (Optimistic Lock), hỗ trợ liên kết ca gãy 2 khung qua split_group_id (V9) |
| `shift_swaps` | `scheduling` | PostgreSQL | — | `tenant_id,work_shift_id`; `tenant_id,status` | Yêu cầu đổi ca thuộc scheduling (chống tự đổi với chính mình + Optimistic Lock) liên kết với luồng duyệt (V8) |
| `attendance_sessions` | `attendance` | PostgreSQL | — | `tenant_id,client_session_id` (UQ); `tenant_id,user_id` (UQ); `tenant_id,user_id,work_shift_id` (UQ) | Phiên làm việc neo theo sessionId/clientSessionId, chụp snapshot chính sách ca lúc check-in (V5/V6) để tính công nhất quán |
| `attendance_events` | `attendance` | PostgreSQL | `evidence_json` | `tenant_id,event_id` (UQ); `tenant_id,session_id` (UQ) | Biên nhận sự kiện chấm công bất biến kèm request_fingerprint, result_status & outcome (ACCEPTED/CHECKED_OUT/PENDING_REVIEW) (V5) |
| `attendance_corrections` | `attendance` | PostgreSQL | — | `tenant_id,user_id,request_id` (UQ) | Giải trình bổ sung công gắn theo ca kể cả khi thiếu phiên, ngoại lệ miễn ảnh (V5), hạn 48h, nộp trễ & bổ sung mốc giờ (V6) |
| `attendance_correction_evidence` | `attendance` | PostgreSQL | — | — | Nhiều tệp bằng chứng đính kèm cho cùng một đơn giải trình (đặc biệt đơn quá hạn 48h) (V6) |
| `attendance_geofence_alerts` | `attendance` | PostgreSQL | — | `tenant_id,session_id` (UQ) | Cảnh báo vượt vùng GPS xác nhận sau 2 heartbeat ngoài vùng liên tiếp (V6) |
| `attendance_verified_intervals` | `attendance` | PostgreSQL | — | — | Khoảng vượt vùng đã được quản lý xác minh & duyệt trừ phút công (hoặc chuyển kỳ khóa) (V6) |
| `attendance_absence_confirmations` | `attendance` | PostgreSQL | — | — | Xác nhận vắng mặt chính thức do Quản lý phê duyệt sau khi quá hạn đồng bộ 24h không có check-in/phép/đổi ca (V6) |
| `attendance_correction_notices` | `attendance` | PostgreSQL | — | — | Ghi nhận mốc thời điểm thông báo thiếu công hiển thị lần đầu trên app để tính cửa sổ giải trình 48h (V6) |
| `hr_requests` | `requests_approvals` | PostgreSQL | — | `tenant_id,status`; `tenant_id,dedupe_key` (UQ) | 8 loại đơn từ (LEAVE, OVERTIME, SHIFT_SWAP, CORRECTION, RESIGNATION, FACE_REENROLLMENT, LATE_CHECKOUT_REVIEW, LOCKED_PERIOD_ADJUSTMENT) kèm Optimistic Lock & dedupe_key (V8) |
| `approval_logs` | `requests_approvals` | PostgreSQL | — | `tenant_id,request_id,decided_at` | Nhật ký quyết định phê duyệt từng đơn từ (bắt buộc comment lý do xác nhận khi duyệt sửa công thủ công) |
| `evidence_attachments` | `requests_approvals` | PostgreSQL | — | `tenant_id,user_id,id` | Metadata kiểm soát quyền sở hữu tệp ảnh/tài liệu bằng chứng cho đơn giải trình & HR requests (V8) |
| `pay_policies` | `payroll` | PostgreSQL | `sealed` | — | Chính sách lương 2 chế độ (BLLĐ 2019: OT 1.5x, đêm 1.3x, cuối tuần 2.0x, lễ 3.0x/3.9x) kèm version & sealed AES-256-GCM (V7) |
| `payroll_assignments` | `payroll` | PostgreSQL | — | `tenant_id,user_id,valid_from,valid_to` | Gán chính sách lương cho từng nhân viên theo khoảng ngày hiệu lực valid_from..valid_to (V7) |
| `payroll_runs` | `payroll` | PostgreSQL | — | — | Kỳ chốt lương tháng/tuần (DRAFT -> LOCKED -> PAID) có Optimistic Locking (V1/V7) |
| `payslips` | `payroll` | PostgreSQL | `gross_amount`, `net_amount`, `sealed` | `tenant_id,payroll_run_id,user_id,period_start` (UQ); `tenant_id,user_id,period_end` | Phiếu lương cá nhân theo kỳ riêng (period_start..period_end) với payload tài chính mã hóa AES-256-GCM trong sealed (V7) |
| `payroll_locked_days` | `payroll` | PostgreSQL | — | — | Khóa cứng từng ngày công đã chốt lương theo (tenant_id, user_id, work_date) kể cả ngày nghỉ để chống tính lương trùng (V7) |
| `timesheets` | `payroll` | PostgreSQL | `sealed` | `tenant_id,user_id,work_date`; `tenant_id,user_id,shift_id` | Bảng công đóng băng theo ngày địa phương, chi nhánh và ca làm việc (chi tiết công mã hóa AES-256-GCM) (V7) |
| `payroll_lines` | `payroll` | PostgreSQL | `sealed` | — | Chi tiết từng dòng thu nhập/khấu trừ/OT/ca đêm của phiếu lương (mã hóa AES-256-GCM) (V7) |
| `payroll_receipts` | `payroll` | PostgreSQL | `sealed` | `created_at` | Biên nhận Idempotency-Key cho mọi mutation lương chống chốt trùng khi retry/gửi đồng thời (V7) |
| `audit_logs` | `audit_notifications` | PostgreSQL | — | `tenant_id,created_at`; `tenant_id,actor_id,created_at` | Nhật ký kiểm toán 6 trường bất biến — khóa ở tầng PostgreSQL bằng trigger trg_audit_logs_immutable cấm UPDATE/DELETE (V8) |
| `notifications` | `audit_notifications` | PostgreSQL | — | `tenant_id,user_id,created_at`; `tenant_id,user_id,dedupe_key` (UQ) | Hộp thư thông báo cá nhân có reference_id và dedupe_key chống gửi trùng cảnh báo/phiếu lương (V8) |
| `branch_daily_revenues` | `cafe_revenue` | PostgreSQL | — | `tenant_id,branch_id,revenue_date` (UQ); `tenant_id,branch_id,revenue_date` | Sổ doanh thu ngày theo chi nhánh chuỗi CAFE (OPEN -> LOCKED), cờ cảnh báo chậm chốt 3d/7d & Optimistic Lock (V9) |
| `revenue_change_logs` | `cafe_revenue` | PostgreSQL | — | `tenant_id,revenue_id,created_at` | Lịch sử thay đổi doanh thu bất biến (DB trigger cấm UPDATE/DELETE), lưu cả hành vi cố sửa bản ghi LOCKED (BLOCKED_EDIT_LOCKED) (V9) |
| `revenue_edit_requests` | `cafe_revenue` | PostgreSQL | — | `tenant_id,status,created_at` | Yêu cầu xin sửa doanh thu đã LOCKED (Kế toán tạo kèm lý do bắt buộc -> chỉ OWNER/ADMIN duyệt) (V9) |

## 4. End-to-End Business & Technical Workflows
### 4.1. Chấm công 3 yếu tố (SFace ONNX + EC P-256) & Xử lý Offline 24h
> Nhân viên chấm công 1 chạm -> trích vector SFace 128-d và ký EC P-256 trên máy -> Server tự tính cosine >= 0.85 và kiểm tra GPS/BSSID; hỗ trợ hàng đợi mã hóa QueueCipher trong hạn 24h & tự xử lý check-out muộn sau tự đóng ca (TC-010).
```mermaid
sequenceDiagram
  autonumber
  participant MobileApp as App Android (SFace + Keystore)
  participant Attendance as Attendance API
  participant Biometrics as Biometrics 1:1 (Server)
  participant PostgresDB as PostgreSQL 16
  participant LocalQueue as Room DB + QueueCipher
  MobileApp->>MobileApp: Thu GPS 4 tầng, Wi-Fi BSSID, quét mặt liên tục (SFace 128-d) & ký EC P-256
  alt Tiền kiểm cục bộ KHÔNG đạt (Mock GPS / sai Wi-Fi / liveness trượt / góc > 30°)
    MobileApp->>MobileApp: Xóa ảnh tạm ngay (Zero-Trash) & báo nguyên nhân lỗi (không lưu queue)
  else Đạt tiền kiểm & CÓ MẠNG
    MobileApp->>Attendance: POST /attendance/check-in|out (JWT, X-Device-Id, eventId, SignedFace <= 64KiB)
    Attendance->>Biometrics: Verify chữ ký EC P-256, chống replay captureId & tính cosine >= 0.85 trên server
    Attendance->>PostgresDB: Lưu phiên/biên nhận (ACID + snapshot policy) & ghi Audit Log 6 trường
    Attendance-->>MobileApp: Trả sessionId, BreakPolicy & outcome (CHECKED_OUT hoặc PENDING_REVIEW)
  else Mất mạng hoặc Server 5xx / Timeout (retryable=true)
    MobileApp->>LocalQueue: Mã hóa bằng chứng (QueueCipher) vào FIFO Queue kèm eventId & clientSessionId (hạn 24h)
  end
```

### 4.2. Xếp ca tuần / Ca gãy 2 khung & Chốt lương 2 chế độ mã hóa AES-256-GCM
> Quản lý xếp lịch 6 mẫu ca hoặc ca gãy 2 khung giờ tùy chỉnh trên Android Admin Hub -> cuối kỳ Kế toán/HR kiểm tra trước (preview) và Kế toán/Chủ chốt khóa (LOCKED -> PAID) theo BLLĐ 2019.
```mermaid
sequenceDiagram
  autonumber
  participant AdminUI as Android Admin Hub
  participant Scheduling as Scheduling
  participant Payroll as Payroll Engine
  participant PostgresDB as PostgreSQL 16
  participant AuditNotify as Audit & Notifications
  AdminUI->>Scheduling: POST /shifts/roster/bulk hoặc /roster/split (ca gãy 2 khung split_group_id)
  Scheduling->>PostgresDB: Kiểm tra chống chồng ca (409), Clopening Guard (480p) & lưu lịch theo Chi nhánh
  AdminUI->>Payroll: POST /payroll/preview -> POST /payroll/runs (kèm Idempotency-Key UUID)
  alt Nhân viên Công ty (MONTHLY_FIXED)
    Payroll->>PostgresDB: Tính lương tháng cố định (mẫu số cả tháng), xét phép, đi muộn & OT
  else Nhân viên Quán Cafe (HOURLY_SHIFT)
    Payroll->>PostgresDB: Tính theo phút thực/làm tròn 15p/khoán ca + đêm +30%, OT 150%/200%/300%/390%
  end
  Payroll->>PostgresDB: Khóa payroll_locked_days + mã hóa AES-256-GCM (timesheets, payslips, payroll_lines)
  Payroll->>AuditNotify: Ghi 1 Audit Log chốt lương bất biến & đẩy thông báo phát hành phiếu lương
  Payroll-->>AdminUI: Trả bảng lương & cung cấp dữ liệu Labor Cost % cho cafe_revenue
```

### 4.3. Vận hành Chuỗi Cafe — Mã mời 1h, Sổ doanh thu LOCKED & Labor Cost %
> Quản lý tạo mã mời 1h & duyệt nhân viên (khóa 1 chi nhánh); Kế toán nhập/chốt sổ doanh thu ngày, xin sửa bản ghi đã khóa (OWNER duyệt) và theo dõi tỷ lệ Labor Cost %.
```mermaid
sequenceDiagram
  autonumber
  participant Staff as Nhân viên mới
  participant Accountant as Kế toán / Quản lý
  participant Owner as Chủ chuỗi (OWNER)
  participant RevenueAPI as Identity & CafeRevenue
  participant PostgresDB as PostgreSQL 16 (Triggers)
  Accountant->>RevenueAPI: POST /branches/{id}/invites (tạo mã mời hạn cứng 60 phút)
  Staff->>RevenueAPI: POST /auth/join-by-code -> PENDING_APPROVAL -> Quản lý duyệt (khóa branch_locked=true)
  Accountant->>RevenueAPI: POST /revenues (OPEN) -> POST /revenues/{id}/lock (LOCKED + Optimistic Lock)
  alt Cố sửa trực tiếp bản ghi đã LOCKED
    RevenueAPI->>PostgresDB: Chặn 409 REVENUE_LOCKED nhưng vẫn commit vết BLOCKED_EDIT_LOCKED vào revenue_change_logs
  else Gửi yêu cầu sửa hợp lệ kèm lý do bắt buộc
    Accountant->>RevenueAPI: POST /revenues/{id}/edit-requests (proposedRevenue + reason)
    Owner->>RevenueAPI: POST /revenues/edit-requests/{reqId}/decision (chỉ OWNER/ADMIN duyệt)
    RevenueAPI->>PostgresDB: Cập nhật doanh thu & ghi lịch sử EDIT_APPROVED bất biến
  end
  Owner->>RevenueAPI: GET /revenues/summary (Tổng doanh thu, Quỹ lương từ PayrollQueryPort & Labor Cost %)
```

## 5. API Surface & Domain Event Contracts
### 5.1. External API Inventory
| Method & Path | Module | Auth / Roles | Idempotent | Rate Limit | Thao Tác Nhạy Cảm / Ghi Chú |
| :--- | :--- | :--- | :---: | :--- | :--- |
| `POST /api/v1/auth/login, /refresh, /logout, /change-password` | `identity_tenant` | Public / JWT (All) | — | Strict | Chặn EMPLOYEE vào WEB_ADMIN (403 WEB_ADMIN_FORBIDDEN) + Refresh Token Rotation & Reuse Detection |
| `POST /api/v1/organizations/onboarding & PUT /mode` | `identity_tenant` | Public / OWNER (OWNER) | — | Admin | Chỉ OWNER đổi orgType (OFFICE/CAFE/HYBRID); hỗ trợ seedDemoData cho CAFE |
| `POST /api/v1/branches/{id}/invites, /auth/join-by-code, /users/{id}/unlink-branch & PUT /users/{id}/pay-rate` | `identity_tenant` | JWT / Public (OWNER, ADMIN, HR, ACCOUNTANT, MANAGER, EMPLOYEE) | — | Strict | Mã mời hạn 60 phút, duyệt gia nhập (gồm HR), khóa cứng 1 chi nhánh (409 ALREADY_LOCKED_TO_BRANCH), hủy liên kết có lý do & cập nhật đơn giá lương (OWNER/HR/ACCOUNTANT) |
| `PUT /api/v1/branches/{branchId}/location-wifi, /temp-out-policy & POST /devices/{userId}/approve-reset` | `identity_tenant` | JWT + Branch ABAC (OWNER, ADMIN, MANAGER) | ✅ | Standard | MANAGER sửa chi nhánh khác trả 403 BRANCH_ACCESS_DENIED; quy định số lần & phút TEMP_OUT chỉ OWNER/MANAGER; duyệt reset thiết bị 1:1 giữ nguyên mẫu mặt |
| `GET /api/v1/biometrics/status & POST /biometrics/enroll` | `biometrics` | JWT + X-Device-Id + EC P-256 (EMPLOYEE, MANAGER, HR, ACCOUNTANT) | ✅ | Strict | SFace 128-d ký EC P-256, mã hóa AES-256-GCM keyring, trạng thái REENROLLMENT_REQUIRED & quyền thay mẫu dùng 1 lần |
| `POST /api/v1/shifts/roster/bulk, /roster/split & /shifts/{id}/swap-requests` | `scheduling` | JWT + Branch ABAC (OWNER, ADMIN, HR, MANAGER, EMPLOYEE) | ✅ | Standard | 6 mẫu ca, xếp ca gãy 2 khung (split_group_id), chặn chồng giờ (409) & Clopening Guard (480p) |
| `POST /api/v1/attendance/check-in, /check-out, /temp-out, /temp-in, /break/*, /heartbeat` | `attendance` | JWT + X-Device-Id + EC P-256 (EMPLOYEE, MANAGER, HR, ACCOUNTANT) | ✅ | Peak 08:00 | Idempotent eventId + clientSessionId; giới hạn JSON 64 KiB; hạn đồng bộ 24h; check-out muộn trong hạn tự khớp/đẩy PENDING_REVIEW (TC-010) |
| `POST /api/v1/attendance/corrections & /absences/confirm` | `attendance` | JWT + Idempotency-Key (EMPLOYEE, MANAGER, OWNER) | ✅ | Standard | Giải trình theo ca kể cả khi thiếu phiên, hạn 48h + nộp trễ nhiều bằng chứng, miễn ảnh khi quá hạn/mất máy (TC-011) |
| `POST /api/v1/requests, /approvals/{id}/decision & /manual-adjustments/{id}/review` | `requests_approvals` | JWT + Branch ABAC (EMPLOYEE, MANAGER, HR, OWNER, ACCOUNTANT) | — | Standard | 8 loại đơn, expectedVersion (409 Optimistic Lock), ACCOUNTANT thẩm định LOCKED_PERIOD_ADJUSTMENT & xác nhận/gắn cờ sửa công thủ công |
| `POST /api/v1/payroll/policies, /preview, /runs, /runs/{id}/pay & GET /policies, /runs, /reports` | `payroll` | JWT + Idempotency-Key (OWNER, HR, ACCOUNTANT, MANAGER, EMPLOYEE) | ✅ | Admin | Maker-Checker: HR/MANAGER chỉ preview, OWNER/ACCOUNTANT chốt LOCKED -> PAID & cấu hình policy (GET /policies lấy policyId/version tránh 409); mã hóa AES-256-GCM |
| `POST /api/v1/revenues, /{id}/lock, /{id}/edit-requests, /check-overdue & GET /summary` | `cafe_revenue` | JWT + RBAC (OWNER, ACCOUNTANT, MANAGER) | — | Admin | 3 tầng kiểm soát: MANAGER Cafe nhập OPEN -> ACCOUNTANT nhập/chốt LOCKED & xin sửa -> OWNER chỉ xem biểu đồ/Labor Cost % & duyệt sửa khóa; cố sửa bản khóa ghi BLOCKED_EDIT_LOCKED |
| `GET /api/v1/analytics/work-hours/summary & /employees/{id}` | `attendance` | JWT + Branch ABAC (OWNER, ADMIN, HR, ACCOUNTANT, MANAGER) | ✅ | Standard | Tổng hợp giờ công toàn chuỗi / chi nhánh / từng nhân sự theo Ngày/Tuần qua contracts/ (tuân thủ ArchUnit); MANAGER bị khóa Branch ABAC |
| `GET /api/v1/manager/live-presence, POST /manager/geofence-alerts/{id}/verify, /audit-logs & /notifications` | `audit_notifications` | JWT + Branch ABAC (OWNER, ADMIN, HR, ACCOUNTANT, MANAGER, EMPLOYEE) | ✅ | Standard | audit_logs bất biến bằng DB trigger; thông báo chống trùng dedupe_key; quên check-out tăng cấp 1 bậc; OWNER/MANAGER xác minh trừ giờ cảnh báo vượt vùng qua contracts/ |

### 5.2. Domain Event Pub/Sub Flow
```mermaid
flowchart LR
  M_identity_tenant["🧩 Định Danh, Tổ Chức, Chi Nhánh & Mã Mời"]
  EV_1_CafeDemoSeedRequestedEvent(["⚡ CafeDemoSeedRequestedEvent<br/><i>at-least-once</i>"])
  M_identity_tenant -- "publish" --> EV_1_CafeDemoSeedRequestedEvent
  M_scheduling["🧩 Xếp Ca, Ca Gãy 2 Khung & Đổi Ca"]
  EV_1_CafeDemoSeedRequestedEvent -. "subscribe" .-> M_scheduling
  EV_2_ShiftSwapRequestedEvent(["⚡ ShiftSwapRequestedEvent<br/><i>at-least-once</i>"])
  M_scheduling -- "publish" --> EV_2_ShiftSwapRequestedEvent
  M_requests_approvals["🧩 Đơn Từ, Phê Duyệt RBAC & Đối Soát Chéo"]
  EV_2_ShiftSwapRequestedEvent -. "subscribe" .-> M_requests_approvals
  M_attendance["🧩 Chấm Công, Hiện Diện & Giải Trình 48h"]
  EV_3_AttendanceRecorded(["⚡ AttendanceRecorded<br/><i>at-least-once</i>"])
  M_attendance -- "publish" --> EV_3_AttendanceRecorded
  M_audit_notifications["🧩 Kiểm Toán Bất Biến & Thông Báo Chống Trùng"]
  EV_3_AttendanceRecorded -. "subscribe" .-> M_audit_notifications
  M_payroll["🧩 Bảng Công & Tính Lương 2 Chế Độ (AES-GCM)"]
  EV_3_AttendanceRecorded -. "subscribe" .-> M_payroll
  EV_4_RequestApproved(["⚡ RequestApproved<br/><i>at-least-once</i>"])
  M_requests_approvals -- "publish" --> EV_4_RequestApproved
  EV_4_RequestApproved -. "subscribe" .-> M_scheduling
  EV_4_RequestApproved -. "subscribe" .-> M_attendance
  M_biometrics["🧩 Sinh Trắc Khuôn Mặt 1:1 (SFace + EC P-256)"]
  EV_4_RequestApproved -. "subscribe" .-> M_biometrics
  EV_4_RequestApproved -. "subscribe" .-> M_audit_notifications
  EV_5_PayrollLocked(["⚡ PayrollLocked<br/><i>at-least-once</i>"])
  M_payroll -- "publish" --> EV_5_PayrollLocked
  EV_5_PayrollLocked -. "subscribe" .-> M_audit_notifications
  M_cafe_revenue["🧩 Doanh Thu Chuỗi Cafe & Labor Cost % (V9)"]
  EV_5_PayrollLocked -. "subscribe" .-> M_cafe_revenue
```
| Event | Producer | Consumers | Channel / Delivery | Payload |
| :--- | :--- | :--- | :--- | :--- |
| `CafeDemoSeedRequestedEvent` | `identity_tenant` | `scheduling` | `Spring domain event (in-tx)` (at-least-once) | `{ tenantId, branchIds, ownerId }` |
| `ShiftSwapRequestedEvent` | `scheduling` | `requests_approvals` | `Spring domain event (in-tx)` (at-least-once) | `{ tenantId, swapId, workShiftId, requesterId, targetUserId }` |
| `AttendanceRecorded` | `attendance` | `audit_notifications`, `payroll` | `in-process contract` (at-least-once) | `{ tenantId, sessionId, eventId, userId, outcome }` |
| `RequestApproved` | `requests_approvals` | `scheduling`, `attendance`, `biometrics`, `audit_notifications` | `in-process contract (same tx)` (at-least-once) | `{ requestId, requestType, approverId, reason, payload }` |
| `PayrollLocked` | `payroll` | `audit_notifications`, `cafe_revenue` | `ACID + PayrollQueryPort` (at-least-once) | `{ payrollRunId, periodStart, periodEnd, totalPayslips }` |

## 6. Core Entity State Machines
### 6.1. AttendanceSession
> Vòng đời phiên chấm công neo theo sessionId/clientSessionId, hỗ trợ ca đêm qua 00:00, cảnh báo 2-heartbeat liên tiếp và tự khớp check-out đến trong hạn 24h sau khi tự đóng ca (TC-010).
```mermaid
stateDiagram-v2
  state "Đã xếp ca" as Scheduled
  state "Đang làm việc" as Present
  state "Đang nghỉ giữa ca" as OnBreak
  state "Ra ngoài tạm thời" as TemporarilyAway
  state "Vượt ranh giới (Cảnh báo)" as OutOfBounds
  state "Chờ giải trình / Xem xét" as PendingCorrection
  state "Đã kết thúc ca" as CheckedOut
  [*] --> Scheduled
  Scheduled --> Present : Check-in 3 yếu tố hợp lệ (server cosine >= 0.85)
  Present --> OnBreak : Vào giờ nghỉ giữa ca
  OnBreak --> Present : Hết giờ nghỉ giữa ca
  Present --> TemporarilyAway : Xin ra ngoài tạm thời (TEMP_OUT)
  TemporarilyAway --> Present : TEMP_IN đã xác minh
  Present --> OutOfBounds : 2 Heartbeat liên tiếp báo ngoài vùng
  OutOfBounds --> Present : Quay lại vùng làm việc
  Present --> CheckedOut : Check-out 3 yếu tố hợp lệ tại chi nhánh phiên
  Present --> PendingCorrection : Quên Check-out (tự đóng ca)
  PendingCorrection --> CheckedOut : Check-out hợp lệ đến trong hạn 24h & bảng công còn mở
  PendingCorrection --> PendingCorrection : Check-out đến trong hạn 24h nhưng bảng công đã duyệt/chốt
  PendingCorrection --> CheckedOut : Quản lý duyệt giải trình đủ 2 mốc thực tế
```

| Từ Trạng Thái | Sang Trạng Thái | Ý Nghĩa | Điều Kiện Kỹ Thuật / Rule |
| :--- | :--- | :--- | :--- |
| **Đã xếp ca** | **Đang làm việc** | Check-in 3 yếu tố hợp lệ (server cosine >= 0.85) | `DeviceBound && EC-P256-Signed && WifiBssidMatch && GpsInBranchRadius && !isMock && FaceScore >= 0.85` |
| **Đang làm việc** | **Đang nghỉ giữa ca** | Vào giờ nghỉ giữa ca | `BreakPolicy == FIXED_WINDOW (Auto) \|\| FLEXIBLE_DURATION (StartBreak)` |
| **Đang nghỉ giữa ca** | **Đang làm việc** | Hết giờ nghỉ giữa ca | `EndBreak \|\| BreakWindowEnded` |
| **Đang làm việc** | **Ra ngoài tạm thời** | Xin ra ngoài tạm thời (TEMP_OUT) | `DeviceBound && NewSignedFace && MandatoryReason` |
| **Ra ngoài tạm thời** | **Đang làm việc** | TEMP_IN đã xác minh | `DeviceBound && NewSignedFace && GpsWifiOfSessionBranch` |
| **Đang làm việc** | **Vượt ranh giới (Cảnh báo)** | 2 Heartbeat liên tiếp báo ngoài vùng | `HeartbeatEnabled && !OnBreak && !TempOut && ConsecutiveOutside >= 2 (chỉ cảnh báo, không tự trừ công)` |
| **Vượt ranh giới (Cảnh báo)** | **Đang làm việc** | Quay lại vùng làm việc | `HeartbeatBackInsideBranch -> CloseGeofenceAlert` |
| **Đang làm việc** | **Đã kết thúc ca** | Check-out 3 yếu tố hợp lệ tại chi nhánh phiên | `CheckOutVerified(sessionBranch) -> StopMonitoring && UnlockNextSplitShift` |
| **Đang làm việc** | **Chờ giải trình / Xem xét** | Quên Check-out (tự đóng ca) | `AutoCloseJob -> NotifyEmployee + Escalate 1 cấp (NV->QL->Chủ)` |
| **Chờ giải trình / Xem xét** | **Đã kết thúc ca** | Check-out hợp lệ đến trong hạn 24h & bảng công còn mở | `TC-010: Cập nhật giờ quét thực tế, bỏ chờ giải trình (không cần lập đơn)` |
| **Chờ giải trình / Xem xét** | **Chờ giải trình / Xem xét** | Check-out đến trong hạn 24h nhưng bảng công đã duyệt/chốt | `TC-010: Giữ nguyên công đã chốt & tự đẩy hàng đợi quản lý xem xét (PENDING_REVIEW)` |
| **Chờ giải trình / Xem xét** | **Đã kết thúc ca** | Quản lý duyệt giải trình đủ 2 mốc thực tế | `ManagerApprovedCorrection (kèm lý do + cảnh báo đối soát Kế toán/Chủ) && AuditLog` |

### 6.2. HrRequest (8 Loại Đơn & Phê Duyệt)
> Vòng đời 8 loại đơn (LEAVE, OVERTIME, SHIFT_SWAP, CORRECTION, RESIGNATION, FACE_REENROLLMENT, LATE_CHECKOUT_REVIEW, LOCKED_PERIOD_ADJUSTMENT) chống duyệt trùng bằng Optimistic Locking.
```mermaid
stateDiagram-v2
  state "Chờ phê duyệt" as Pending
  state "Đã duyệt" as Approved
  state "Từ chối" as Rejected
  state "Nhân viên tự hủy" as Cancelled
  [*] --> Pending
  Pending --> Approved : Quản lý/HR/Chủ duyệt (khớp expectedVersion, cấm tự duyệt)
  Pending --> Rejected : Quản lý/HR/Chủ từ chối kèm lý do
  Pending --> Cancelled : Chủ đơn hủy trước khi duyệt
```

| Từ Trạng Thái | Sang Trạng Thái | Ý Nghĩa | Điều Kiện Kỹ Thuật / Rule |
| :--- | :--- | :--- | :--- |
| **Chờ phê duyệt** | **Đã duyệt** | Quản lý/HR/Chủ duyệt (khớp expectedVersion, cấm tự duyệt) | `BranchABAC && version++ && SideEffect(ShiftSwap/FaceGrant/Correction) && CrossCheckAlert && AuditLog` |
| **Chờ phê duyệt** | **Từ chối** | Quản lý/HR/Chủ từ chối kèm lý do | `BranchABAC && version++ && RecordApprovalLog && NotifyEmployee` |
| **Chờ phê duyệt** | **Nhân viên tự hủy** | Chủ đơn hủy trước khi duyệt | `userId == jwt.sub && status == PENDING` |

### 6.3. PayrollRun (Kỳ Chốt Lương Mã Hóa)
> Vòng đời kỳ chốt công & thanh toán lương 2 chế độ (MONTHLY_FIXED / HOURLY_SHIFT), khóa ngày chống trùng và mã hóa AES-256-GCM.
```mermaid
stateDiagram-v2
  state "Nháp / Đang kiểm tra (Preview)" as Draft
  state "Đã chốt & khóa ngày công" as Locked
  state "Đã chi trả" as Paid
  [*] --> Draft
  Draft --> Locked : OWNER/HR/ACCOUNTANT/MANAGER chốt kỳ (Idempotency-Key)
  Locked --> Paid : Kế toán/Chủ xác nhận đã thanh toán
```

| Từ Trạng Thái | Sang Trạng Thái | Ý Nghĩa | Điều Kiện Kỹ Thuật / Rule |
| :--- | :--- | :--- | :--- |
| **Nháp / Đang kiểm tra (Preview)** | **Đã chốt & khóa ngày công** | OWNER/HR/ACCOUNTANT/MANAGER chốt kỳ (Idempotency-Key) | `Lock payroll_locked_days && Encrypt AES-256-GCM Payslips/Timesheets && version++ && AuditLog` |
| **Đã chốt & khóa ngày công** | **Đã chi trả** | Kế toán/Chủ xác nhận đã thanh toán | `MarkPaid && NotifyEmployees && AuditLog` |

### 6.4. BranchDailyRevenue (Sổ Doanh Thu Chuỗi Cafe)
> Vòng đời sổ doanh thu ngày theo chi nhánh (V9): cho phép sửa khi OPEN, khóa cứng khi LOCKED và buộc đi qua quy trình xin sửa do OWNER duyệt.
```mermaid
stateDiagram-v2
  state "Đang mở (OPEN)" as Open
  state "Đã chốt khóa (LOCKED)" as Locked
  state "Chờ Chủ duyệt sửa" as EditRequested
  [*] --> Open
  Open --> Open : Cập nhật doanh thu / Cảnh báo chậm chốt 3d (Kế toán) & 7d (Chủ)
  Open --> Locked : Kế toán/Chủ chốt khóa sổ ngày (Optimistic Lock)
  Locked --> Locked : Cố sửa trực tiếp bản ghi đã khóa
  Locked --> EditRequested : Kế toán gửi yêu cầu sửa kèm lý do bắt buộc
  EditRequested --> Locked : OWNER/ADMIN phê duyệt hoặc từ chối sửa
```

| Từ Trạng Thái | Sang Trạng Thái | Ý Nghĩa | Điều Kiện Kỹ Thuật / Rule |
| :--- | :--- | :--- | :--- |
| **Đang mở (OPEN)** | **Đang mở (OPEN)** | Cập nhật doanh thu / Cảnh báo chậm chốt 3d (Kế toán) & 7d (Chủ) | `UPDATE_OPEN -> Append revenue_change_logs (immutable)` |
| **Đang mở (OPEN)** | **Đã chốt khóa (LOCKED)** | Kế toán/Chủ chốt khóa sổ ngày (Optimistic Lock) | `Set locked_by, locked_at, version++ -> Append LOCK log` |
| **Đã chốt khóa (LOCKED)** | **Đã chốt khóa (LOCKED)** | Cố sửa trực tiếp bản ghi đã khóa | `409 REVENUE_LOCKED + commit BLOCKED_EDIT_LOCKED (noRollbackFor AppException)` |
| **Đã chốt khóa (LOCKED)** | **Chờ Chủ duyệt sửa** | Kế toán gửi yêu cầu sửa kèm lý do bắt buộc | `Create revenue_edit_requests (PENDING) + Append EDIT_REQUESTED` |
| **Chờ Chủ duyệt sửa** | **Đã chốt khóa (LOCKED)** | OWNER/ADMIN phê duyệt hoặc từ chối sửa | `Update total_revenue (nếu duyệt) + Append EDIT_APPROVED / EDIT_REJECTED` |

## 7. UI Surfaces & Screen Navigation Flow
> 1 ứng dụng Android Native thống nhất phân luồng theo 6 vai trò & mô hình (OFFICE / CAFE / HYBRID): nhân viên đi làm ca vào HomeActivity chấm công SFace 3 yếu tố, còn OWNER/ADMIN vào thẳng AdminHubActivity (Dashboard theo Role + 7 phân hệ quản trị).
```mermaid
flowchart LR
  subgraph Surf_mobile_android["🎨 Surface: mobile_android"]
    MobAuth["🔓 Login / Onboarding / Join By Invite (1h)<br/><code>Login / OrgOnboarding / JoinByInvite</code>"]
    MobCheckIn["🔒 Trang chủ Ca & Chấm công SFace 3 Yếu tố<br/><code>HomeActivity / FaceVerification</code>"]
    MobShifts["🔒 Lịch ca 7 ngày & Đổi ca<br/><code>WeeklyScheduleActivity</code>"]
    MobRequests["🔒 Đơn từ & Giải trình công 48h<br/><code>AttendanceCorrectionActivity</code>"]
    MobPayslips["🔒 Công & Lương cá nhân (2 chế độ)<br/><code>MonthlyTimesheetActivity</code>"]
    MobAdminHub["🛡️ Android Admin Hub (Role Dashboard + 8 Phân hệ & Biểu đồ)<br/><code>AdminHub / Branches / Users / Roster / WorkHours / Payroll / Revenue / Audit</code>"]
  end
  MobAuth -- "Đăng nhập vai trò đi làm ca [EMPLOYEE/MANAGER/HR/ACCOUNTANT]" --> MobCheckIn
  MobAuth -- "Vào thẳng Dashboard Quản trị [OWNER/ADMIN]" --> MobAdminHub
  MobCheckIn -- "Xem lịch ca" --> MobShifts
  MobCheckIn -- "Giải trình công" --> MobRequests
  MobShifts -- "Xem công & lương" --> MobPayslips
  MobCheckIn -- "Mở Admin Hub [MANAGER/HR/ACCOUNTANT]" --> MobAdminHub
```

| Surface | Layout Shell | Các Màn Hình / Routes Chính |
| :--- | :--- | :--- |
| **mobile_android** | `bottom-tab-mobile-offline` | Login / Org Onboarding / Join By Invite (1h), Check-in 3-Factor (SFace ONNX + EC P-256) & E-Ticket, Weekly Shift & Swap, Requests, Violations & 48h Corrections, Timesheets & Payslips (Dual-Mode), Directory & Profile (Read-Only Hourly Rate), Admin Hub (Role-Based Dashboard, Branches, Users & Invites, Split Roster, Work Hours Analytics, Payroll 3-Step LOCKED->PAID, Revenue Charts 3-Tier & Labor Cost, Audit Logs) |

## 8. Security, Resilience & AI Pipeline
* **Auth Mechanism:** JWT HS256 (sub, tenantId, role, empType, branchId, jti) + Refresh Token Rotation & Reuse Detection + Device Binding 1:1 (X-Device-Id + EC P-256 SPKI) + Idempotency-Key UUID + 64 KiB Payload Limit cho API M3.
* **Tenant / Ownership Isolation:** Mọi bảng nghiệp vụ có tenant_id UUID NOT NULL + Composite Unique/FK (tenant_id, id) + Composite Index; mọi truy vấn trích cứng tenant_id từ JWT (cấm tin client body) kết hợp Branch ABAC cho MANAGER.

### 8.1. RBAC / Ownership Permission Matrix
| Role | Resource | Actions | Điều Kiện Sở Hữu / RLS | Ghi Chú |
| :--- | :--- | :--- | :--- | :--- |
| **EMPLOYEE** | `attendance (self), shifts (self), requests (self), payslips (self), profile (read-only hourly_rate)` | `READ, CREATE, CANCEL` | tenant_id == jwt.tid && user_id == jwt.sub && X-Device-Id ACTIVE && join_status == APPROVED | Bị chặn vào Web Admin (403 WEB_ADMIN_FORBIDDEN); ẩn hoàn toàn Admin Hub trên Android; khóa 1 chi nhánh |
| **MANAGER** | `branches (assigned), invites, roster, approvals, live-presence, payroll preview (branch), revenues OPEN (Cafe branch)` | `READ, CREATE, UPDATE, APPROVE` | branch_id == jwt.branchId (Branch ABAC) | Maker-Checker: KHÔNG được chốt khóa sổ lương (LOCKED) hay khóa doanh thu; chỉ nhập doanh thu OPEN cho chi nhánh CAFE |
| **HR** | `users (trừ OWNER/ADMIN), invites/join/unlink, roster, approvals, payroll preview, audit_logs` | `READ, CREATE, UPDATE, APPROVE` | tenant_id == jwt.tid | Chủ sở hữu vòng đời nhân sự & rà soát công; KHÔNG tạo OWNER/ADMIN, KHÔNG chốt sổ lương hay sửa doanh thu |
| **ACCOUNTANT** | `pay_policies, payroll_runs (LOCKED->PAID), payslips/reports, LOCKED_PERIOD_ADJUSTMENT, manual-adjustments (VERIFY/FLAG), revenues (LOCK + edit-request)` | `READ, CREATE, UPDATE, LOCK, APPROVE, EXPORT` | tenant_id == jwt.tid | Chủ sở hữu tài chính & kiểm soát chéo (2 tầng: lõi lương/đối soát cho cả OFFICE & CAFE + sổ doanh thu tự bật khi CAFE/HYBRID) |
| **ADMIN (IT / Ops)** | `branches (create + GPS/Wi-Fi), users (trừ OWNER), device resets, invites, roster, live-presence, audit_logs` | `READ, CREATE, UPDATE` | tenant_id == jwt.tid | Quản trị vận hành & kỹ thuật — KHÔNG đổi orgType, KHÔNG sửa OWNER, KHÔNG duyệt đơn HR, KHÔNG thao tác lương hay doanh thu |
| **OWNER** | `organizations/mode, branches, users (all roles), pay_policies, payroll_runs, revenues/edit-decisions, audit_logs (read-only)` | `READ, CREATE, UPDATE, APPROVE, LOCK` | tenant_id == jwt.tid | Quyền tối cao về tổ chức & tài chính; độc quyền duyệt sửa doanh thu LOCKED & đổi orgType; audit_logs/revenue_change_logs bất biến |

### 8.2. STRIDE Threat Model
| Category | Target | Threat | Severity | Mitigation |
| :--- | :--- | :--- | :---: | :--- |
| **Spoofing** | `POST /api/v1/attendance/check-in & /biometrics/enroll` | Chấm công hộ bằng máy người khác, phát lại vector cũ (replay) hoặc giả mạo điểm face từ client | **Critical** | Device Binding 1:1 (EC P-256 SPKI) + ký từng lượt quét (captureId anti-replay) + Server tự tính cosine SFace >= 0.85 + Fake GPS 4 tầng + Wi-Fi BSSID |
| **Tampering** | `branch_daily_revenues & Offline Room DB` | Sửa lén doanh thu đã chốt khóa, chỉnh lùi đồng hồ điện thoại hoặc sửa payload hàng đợi offline | **Critical** | DB trigger khóa bất biến revenue_change_logs + ghi vết BLOCKED_EDIT_LOCKED; QueueCipher mã hóa hàng đợi; kiểm tra clockSkew & hạn đồng bộ 24h |
| **Elevation of Privilege** | `Admin Hub APIs, User Role APIs & Branch APIs` | EMPLOYEE gọi API quản trị, HR tự nâng quyền lên OWNER/ADMIN, ADMIN tự sửa OWNER/đổi orgType, MANAGER thao tác chi nhánh khác hoặc dùng lại Refresh Token bị đánh cắp | **Critical** | Spring Security RBAC Deny-by-Default; chặn HR/ADMIN leo thang quyền; Branch ABAC (403 BRANCH_ACCESS_DENIED); Refresh Token Reuse Detection thu hồi toàn bộ phiên |
| **Repudiation** | `Manual Time Adjustments, Revenue Locks & Payroll Runs` | Tranh chấp ai đã sửa công thủ công, chốt sai phiếu lương hoặc thay đổi doanh thu chi nhánh | **High** | Trigger DB cấm UPDATE/DELETE trên audit_logs & revenue_change_logs + bắt buộc lý do & bắn cảnh báo đối soát chéo tới Kế toán/Chủ |

### 8.3. Failure Modes & Resilience Matrix
| Thành Phần | Lỗi Có Thể Xảy Ra | Tác Động | Cơ Chế Giảm Thiểu | SLO |
| :--- | :--- | :--- | :--- | :--- |
| **Mobile Network / Backend 5xx** | Quán cafe rớt mạng hoặc mất phản hồi đúng giờ giao ca | Nhân viên không thể gửi Check-in/out trực tiếp | Mã hóa bằng chứng (QueueCipher) vào Room DB FIFO Queue kèm eventId + clientSessionId; SyncWorker retry backoff <= 5 lần trong hạn 24h; retry sự kiện đã ghi nhận vẫn trả kết quả cũ ngay cả sau hạn | `0% mất dữ liệu chấm công hợp lệ trong cửa sổ 24h` |
| **Peak-Hour Concurrency & Payroll Locking** | Hàng trăm nhân viên check-in trùng, 2 quản lý cùng duyệt 1 đơn hoặc chạy chốt lương đồng thời | Nguy cơ double-session, ghi đè quyết định duyệt hoặc phát hành 2 phiếu lương cùng kỳ | Partial unique index (attendance_one_live_session, attendance_one_recorded_checkout), Optimistic Locking @Version, payroll_locked_days PK(tenant_id,user_id,work_date) & Idempotency-Key receipts | `0% duplicate sessions / duplicate payslips / lost approval updates` |
| **Lost Device / Branch Wi-Fi Down** | Nhân viên mất điện thoại giữa ca hoặc hỏng router Wi-Fi chi nhánh | Không thể check-out bằng thiết bị cũ hoặc không khớp BSSID | Duyệt Reset thiết bị 1:1 (giữ nguyên mẫu mặt gốc, máy mới đọc phiên qua GET /active-session), miễn ảnh giải trình khi mất máy/quá hạn (TC-011), hoặc bật emergency_gps_only_mode có Audit Log | `Phục hồi chấm công < 2 phút, không mất dữ liệu sinh trắc` |

## 9. Active Rules, Skill Router & ADRs
| Pack / Profile | Trạng Thái | Ghi Chú / Lý Do |
| :--- | :---: | :--- |
| `00-CORE_PRINCIPLES.md` | ✅ **BẬT** | Hiến chương lõi bắt buộc cho 100% dự án |
| `domains/backend-architecture.md` | ✅ **BẬT** | Domain Pack đang áp dụng |
| `domains/security-and-auth.md` | ✅ **BẬT** | Domain Pack đang áp dụng |
| `domains/local-first-mobile.md` | ✅ **BẬT** | Domain Pack đang áp dụng |
| `domains/testing-and-quality.md` | ✅ **BẬT** | Domain Pack đang áp dụng |
| `profiles/backend-java-spring.md` | ✅ **BẬT** | Tech Stack Profile đang áp dụng |
| `profiles/mobile-local-first.md` | ✅ **BẬT** | Tech Stack Profile đang áp dụng |
| `domains/devops-deployment.md` | ⬜ TẮT | Đồ án môn học: chỉ cần đóng gói Docker Compose chạy local để demo, không deploy Production/K8s/Cloud. |
| `domains/distributed-microservices.md` | ⬜ TẮT | Strict Gate: Dự án ở Level 2 (50–500 CCU), bắt buộc dùng Modular Monolith khóa biên contracts/ bằng ArchUnit để giữ ACID và tối ưu chi phí vận hành. |
| `domains/event-sourcing-cqrs.md` | ⬜ TẮT | PostgreSQL ACID kết hợp bảng audit_logs và revenue_change_logs bất biến (DB trigger cấm UPDATE/DELETE) đã đáp ứng đủ yêu cầu kiểm toán công/lương/doanh thu. |
| `domains/rule-engine.md` | ⬜ TẮT | Chính sách lương (MONTHLY_FIXED vs HOURLY_SHIFT), 6 mẫu ca, BreakPolicy và RevenuePolicy xử lý bằng Strategy/Policy Pattern trong domain, chưa cần DSL Rule Engine động. |
| `domains/ai-and-resilience.md` | ⬜ TẮT | Chưa tích hợp LLM/GenAI; Face Embedding 1:1 dùng SFace ONNX chạy offline trên Android và so khớp cosine cô lập sau BiometricVerificationPort. |
| `domains/data-streaming-architecture.md` | ⬜ TẮT | Chưa có nhu cầu Data Lakehouse hay Kafka Streaming ở quy mô 50–500 CCU. |
| `domains/serverless-edge.md` | ⬜ TẮT | Đồ án môn học chỉ đóng gói Docker Compose chạy local. |

* **Active Skills:** `business-analyst`, `code-reviewer`, `verification-before-completion`, `caveman-commit`, `debugger`, `git-worktree-workflow`, `receiving-code-review`, `backend-architect`, `tdd`, `database-architect`, `graphify`, `unslop`, `senior-frontend`, `lucian-uxui`, `api-security-audit`
* **Excluded Skill:** ponytail (Level 2–4 áp chuẩn tầng kiến trúc, chỉ bật cho script/hotfix khi yêu cầu)
* **Excluded Skill:** supabase-schema-architect (không dùng Supabase)

### 9.1. Architecture Decision Records (ADR Log)
| ID | Quyết Định | Trạng Thái | Lựa Chọn | Đánh Đổi (Trade-off) |
| :--- | :--- | :---: | :--- | :--- |
| `ADR-001` | **Spring Boot 3 Modular Monolith (8 Modules + ArchUnit), JWT HS256 & Contract Integration Root** | `Accepted` | Giữ 1 Modular Monolith Spring Boot khóa ranh giới bằng 15 luật ArchUnit (9 M2 + 6 M3), tầng integration/ chỉ ghép qua contracts/, JWT HS256 thuần Java 17 (Deny-by-Default) + Refresh Token Reuse Detection, phục vụ App Android Native thống nhất (Nhân viên + Role-Based Admin Hub). | v2.0 ưu tiên Android Native Java cho kiểm soát phần cứng sâu; iOS mở rộng ở v2.1 dùng chung REST API v1. |
| `ADR-002` | **Signed Face Evidence (SFace ONNX 128-d + EC P-256) & AES-256-GCM Encrypted Payroll** | `Accepted` | Android trích vector SFace 128-d offline và ký EC P-256 gắn captureId/eventId; Server tự tính cosine >= 0.85, lưu biên nhận chống replay, mã hóa face_profiles & toàn bộ bảng lương (V7) bằng AES-256-GCM hỗ trợ xoay vòng khóa. | Model sface.onnx (~38.7 MB) làm tăng dung lượng APK và cần hiệu chuẩn ngưỡng 0.85 trên điện thoại thật trước khi phát hành. |
| `ADR-003` | **Session-Anchored TIMESTAMPTZ, 24h Offline Sync Window & Non-Punitive Alerts** | `Accepted` | Neo mọi sự kiện vào attendance_sessions (snapshot policy lúc check-in), tự khớp check-out đến trong hạn 24h sau tự đóng ca (TC-010), yêu cầu 2 heartbeat ngoài vùng liên tiếp mới ghi cảnh báo và chỉ trừ công/ghi vắng mặt khi quản lý xác minh. | State machine và bảng phụ trợ (V5/V6) nhiều hơn, bù lại công bằng tuyệt đối và giảm tranh chấp giải trình. |
| `ADR-004` | **Cafe Chain Operations (V9): Immutable Revenue Ledger, 1h Branch Invites & Cross-Check Controls** | `Accepted` | Tách module độc lập cafe_revenue (OPEN/LOCKED + DB trigger bất biến + ghi vết BLOCKED_EDIT_LOCKED + Labor Cost % nối PayrollQueryPort), mã mời 60 phút + khóa 1 chi nhánh (branch_locked) và tự bắn cảnh báo đối soát sửa công thủ công tới Kế toán/Chủ. | Thêm 5 bảng mới (V9) và 1 module thứ 8, nhưng giữ kiến trúc DAG không vòng lặp nhờ domain event & contracts/. |

## 10. Dev-to-Prod CI/CD Quality Gates & Evolution Triggers
```mermaid
flowchart LR
  Dev["Local Dev"]
  G1["1. Backend (M2 + M3 + cafe_revenue): mvn clean verify trên PostgreSQL 16 thật (V1–V9, 135 tests + 15 luật ArchUnit + OpenAPI oasdiff/Spectral)"]
  Dev --> G1
  G2["2. Mobile Android: ./gradlew testDebugUnitTest assembleDebug (19 unit tests: AdminModule2, SignedFace, Slice1/2/3)"]
  G1 --> G2
  G3["3. Docker Packaging & Security Gate: docker compose -f infra/docker-compose.yml config & nâng version vá 46 CVE trong pom.xml trước release"]
  G2 --> G3
  Prod["Production & Observability"]
  G3 --> Prod
```

### 📈 Evolution Triggers (Khi nào cần nâng cấp kiến trúc?)
* Nhu cầu hỗ trợ iPhone (iOS) chiếm > 30% nhân sự -> Bổ sung client iOS/Flutter dùng chung bộ REST API v1
* CCU > 500 hoặc > 500 chi nhánh check-in dồn lúc 08:00 -> Nâng lên Level 3 (Async Queue cho Face Matching & Payroll Batch)
* Cần tải model SFace động (giảm APK ~38.7 MB) hoặc scale GPU Biometrics -> Tải model ONNX qua Play Feature Delivery / tách service biometrics bằng ADR
