# ARCHITECTURE & WORKFLOW MAP — SmartAttendance v2 — Công Ty & Quán Cafe

> **Summary:** Nền tảng chấm công thông minh & quản lý ca làm việc đa chi nhánh (Multi-Tenant, Multi-Branch) phục vụ cả Công ty/SME (Full-time lương tháng, nghỉ trưa cố định) và Quán Cafe (Part-time ca gãy 4h-6h lương giờ, nghỉ xoay ca, ca đêm qua 00:00).  
> **Complexity Level:** Level 2 · **Risk Gateways:** Financial, PII & Biometrics Security (Bảng lương Payslip, Face Embedding 1:1, GPS, JWT/Refresh Token, Multi-Tenant Isolation, Audit Trail 6 trường, Zero-Trash Data), Offline-First & Anti-Spoofing Integrity (Room DB + FIFO Queue + clientSessionId + Cảnh báo Dead-Letter, Fake GPS 4 tầng, Wi-Fi BSSID đa chi nhánh, Device Binding), Peak-Hour Concurrency (Chống double check-in 08:00 & chuyển ca quán cafe, Optimistic Locking cho duyệt đơn & đổi ca)  
> **Interactive View:** Mở [architecture-blueprint.html](./architecture-blueprint.html) trên trình duyệt để xem 5 tab trực quan.  
> **Chỉnh sửa & Đồng bộ:** Sửa [project-blueprint.json](./project-blueprint.json) rồi chạy lại `bootstrap.py --sync`.

---

## 0. System Context (Bức Tranh Tổng Quan)
```mermaid
flowchart LR
  subgraph Users["👥 Người Dùng"]
    Employee["Nhân viên (Công ty & Quán Cafe)"]
    Manager["Chủ quán / Quản lý chi nhánh"]
    HR["HR / Kế toán"]
  end
  App(["📱 Hệ Thống SmartAttendance v2"])
  subgraph Ext["🌐 Hệ Thống & Thiết Bị Kết Nối"]
    Sensors["GPS, Wi-Fi BSSID & Camera MLKit"]
    Push["Dịch vụ Push Notification (FCM)"]
  end
  Employee -- "Chấm công, xem lịch ca, giải trình & xem lương (Android)" --> App
  Manager -- "Ghim GPS/Wi-Fi quán, duyệt nhanh (App) & xếp ca (Web)" --> App
  HR -- "Chốt công, chạy lương & xuất Excel/PDF (Web Admin)" --> App
  App -- "Thu thập 3 yếu tố chống gian lận (Offline-First)" --> Sensors
  App -- "Gửi cảnh báo rời vùng, nhắc ca & kết quả duyệt" --> Push
```

## 1. System Architecture & Module Boundaries
```mermaid
flowchart LR
  Client["Client / Entrypoints"] --> Gateway["API / Auth & Validation Boundary"]
  Gateway --> identity_tenant["Định Danh & Chi Nhánh<br/>Quản lý tổ chức, đa chi nhánh GPS/Wi-Fi, tài khoản và khóa thiết bị"]
  identity_tenant --> identity_tenant_db[("DB Tổ Chức & Thiết Bị")]
  Gateway --> biometrics["Sinh Trắc Khuôn Mặt<br/>Đăng ký khuôn mặt gốc và so khớp 1:1 chống chấm công hộ"]
  biometrics --> biometrics_db[("DB Vector Khuôn Mặt")]
  Gateway --> scheduling["Xếp Ca & Lịch Tuần<br/>Mẫu ca (BreakPolicy), lịch ca gãy 4h-6h, ca đêm qua 00:00 và đổi ca"]
  scheduling --> scheduling_db[("DB Lịch Ca")]
  Gateway --> attendance["Chấm Công & Hiện Diện<br/>Check-in/out 3 yếu tố, nghỉ giữa ca, Heartbeat và giải trình công"]
  attendance --> attendance_db[("DB Phiên Chấm Công")]
  Gateway --> requests_approvals["Đơn Từ & Phê Duyệt<br/>Nghỉ phép, tăng ca OT, đổi ca, giải trình công và luồng duyệt RBAC"]
  requests_approvals --> requests_approvals_db[("DB Đơn & Phê Duyệt")]
  Gateway --> payroll["Tính Công & Bảng Lương<br/>Chính sách lương 2 chế độ (Tháng cho Công ty / Giờ cho Cafe) và xuất phiếu lương"]
  payroll --> payroll_db[("DB Công & Lương")]
  Gateway --> audit_notifications["Kiểm Toán & Thông Báo<br/>Nhật ký kiểm toán 6 trường bất biến và thông báo đẩy tới nhân viên"]
  audit_notifications --> audit_notifications_db[("DB Kiểm Toán & TB")]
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
```

| Module | Vai Trò Nghiệp Vụ | Contract (Điểm Giao Tiếp) | Nơi Lưu Dữ Liệu |
| :--- | :--- | :--- | :--- |
| **Định Danh & Chi Nhánh** (`identity_tenant`) | Quản lý tổ chức, đa chi nhánh GPS/Wi-Fi, tài khoản và khóa thiết bị | `modules/identity_tenant/contracts/TenantIdentityPort.java` | organizations, branches, branch_wifi_aps, users, user_devices, refresh_tokens |
| **Sinh Trắc Khuôn Mặt** (`biometrics`) | Đăng ký khuôn mặt gốc và so khớp 1:1 chống chấm công hộ | `modules/biometrics/contracts/BiometricVerificationPort.java` | face_profiles (encrypted_embedding BYTEA) |
| **Xếp Ca & Lịch Tuần** (`scheduling`) | Mẫu ca (BreakPolicy), lịch ca gãy 4h-6h, ca đêm qua 00:00 và đổi ca | `modules/scheduling/contracts/ShiftSchedulePort.java` | shift_templates, work_shifts, shift_swaps |
| **Chấm Công & Hiện Diện** (`attendance`) | Check-in/out 3 yếu tố, nghỉ giữa ca, Heartbeat và giải trình công | `modules/attendance/contracts/AttendanceQueryPort.java` | attendance_sessions, attendance_events, attendance_corrections |
| **Đơn Từ & Phê Duyệt** (`requests_approvals`) | Nghỉ phép, tăng ca OT, đổi ca, giải trình công và luồng duyệt RBAC | `modules/requests_approvals/contracts/RequestApprovalPort.java` | hr_requests, approval_logs |
| **Tính Công & Bảng Lương** (`payroll`) | Chính sách lương 2 chế độ (Tháng cho Công ty / Giờ cho Cafe) và xuất phiếu lương | `modules/payroll/contracts/PayrollQueryPort.java` | pay_policies, timesheets, payroll_runs, payslips |
| **Kiểm Toán & Thông Báo** (`audit_notifications`) | Nhật ký kiểm toán 6 trường bất biến và thông báo đẩy tới nhân viên | `modules/audit_notifications/contracts/AuditNotificationPort.java` | audit_logs (immutable), notifications |

## 2. End-to-End Business & Technical Workflows
### 2.1. Chấm công 3 yếu tố đa chi nhánh (Online & Offline-First)
> Nhân viên chấm công 1 chạm -> tiền kiểm 3 yếu tố trên máy -> đẩy lên Backend kèm rẽ nhánh khi thành công, lỗi 4xx hoặc mất mạng.
```mermaid
sequenceDiagram
  autonumber
  participant MobileApp as App Android
  participant Attendance as Attendance (Spring Boot API)
  participant Biometrics as Sinh Trắc 1:1
  participant PostgresDB as PostgreSQL
  participant LocalQueue as Room DB Offline
  MobileApp->>MobileApp: Thu thập GPS, Wi-Fi BSSID và lượt quét mặt liên tục
  alt Tiền kiểm cục bộ KHÔNG đạt
    MobileApp->>MobileApp: Xóa ảnh tạm ngay (Zero-Trash) & báo nguyên nhân lỗi
  else Tiền kiểm đạt & thiết bị ĐANG CÓ MẠNG
    MobileApp->>Attendance: Gửi check-in kèm định danh ca, GPS, Wi-Fi và FaceEvidence có chữ ký
    Attendance->>Attendance: Kiểm tra GPS trong geofence và BSSID Wi-Fi của chi nhánh
    Attendance->>Biometrics: Kiểm tra thiết bị đã liên kết và xác minh khuôn mặt 1:1
    Attendance->>PostgresDB: Mở phiên chấm công (ACID) & ghi Audit Log 6 trường
    Attendance-->>MobileApp: Trả sessionId & BreakPolicy, bật Vé điện tử
  else Mất mạng hoặc Server lỗi 5xx / Timeout
    MobileApp->>LocalQueue: Lưu bằng chứng đã mã hóa trong hàng đợi FIFO, giữ eventId và clientSessionId
  end
```

### 2.2. Xếp ca tuần (Web Admin) & Chốt lương 2 chế độ (Công ty vs Quán Cafe)
> Quản lý xếp lịch ca hành chính hoặc ca gãy 4h-6h trên Web Admin -> cuối kỳ HR chạy chốt lương tự động theo từng loại hợp đồng.
```mermaid
sequenceDiagram
  autonumber
  participant WebAdmin as Web Admin
  participant Scheduling as Xếp Ca
  participant Payroll as Tính Lương
  participant PostgresDB as PostgreSQL
  participant AuditNotify as Kiểm Toán & TB
  WebAdmin->>Scheduling: Gán ca tuần (ca hành chính, ca gãy 4h-6h, ca đêm + BreakPolicy)
  Scheduling->>PostgresDB: Kiểm tra không chồng ca & lưu lịch theo Chi nhánh
  WebAdmin->>Payroll: Chạy chốt công & tính lương kỳ tháng/tuần
  alt Nhân viên Công ty (MONTHLY_FIXED)
    Payroll->>PostgresDB: Tính lương tháng cố định ± đi muộn, phép năm & OT
  else Nhân viên Quán Cafe (HOURLY_SHIFT)
    Payroll->>PostgresDB: Tính lương theo giờ thực tế + phụ cấp ca đêm/ngày lễ
  end
  Payroll->>AuditNotify: Ghi Audit Log chốt lương bất biến & gửi thông báo phiếu lương
  Payroll-->>WebAdmin: Hiển thị bảng lương & cho phép xuất Excel/PDF
```

## 3. Core Entity State Machine (AttendanceSession)
```mermaid
stateDiagram-v2
  state "Đã xếp ca" as Scheduled
  state "Đang làm việc" as Present
  state "Đang nghỉ giữa ca" as OnBreak
  state "Ra ngoài tạm thời" as TemporarilyAway
  state "Vượt ranh giới (Vi phạm)" as OutOfBounds
  state "Chờ giải trình công" as PendingCorrection
  state "Đã kết thúc ca" as CheckedOut
  [*] --> Scheduled
  Scheduled --> Present : Check-in 3 yếu tố hợp lệ
  Present --> OnBreak : Vào giờ nghỉ giữa ca
  OnBreak --> Present : Hết giờ nghỉ giữa ca
  Present --> TemporarilyAway : Xin ra ngoài tạm thời
  TemporarilyAway --> Present : TEMP_IN đã xác minh
  Present --> OutOfBounds : Heartbeat báo ngoài vùng
  OutOfBounds --> Present : Quay lại vùng làm việc
  Present --> CheckedOut : Check-out thành công
  Present --> PendingCorrection : Quên Check-out (tự đóng ca)
  PendingCorrection --> CheckedOut : Check-out trong hạn, bảng công còn sửa được
  PendingCorrection --> PendingCorrection : Check-out trong hạn, tự chuyển quản lý nếu bảng công đã duyệt điều chỉnh hoặc đã chốt
  PendingCorrection --> CheckedOut : Quản lý duyệt giải trình
```

| Từ Trạng Thái | Sang Trạng Thái | Ý Nghĩa | Điều Kiện Kỹ Thuật / Quy Tắc |
| :--- | :--- | :--- | :--- |
| **Đã xếp ca** | **Đang làm việc** | Check-in 3 yếu tố hợp lệ | DeviceBound && WifiBssidMatch && GpsInBranchRadius && !isMock && FaceMatch >= 0.85 |
| **Đang làm việc** | **Đang nghỉ giữa ca** | Vào giờ nghỉ giữa ca | BreakPolicy == FIXED_WINDOW (Auto) \|\| FLEXIBLE_DURATION (StartBreak) |
| **Đang nghỉ giữa ca** | **Đang làm việc** | Hết giờ nghỉ giữa ca | EndBreak \|\| BreakWindowEnded |
| **Đang làm việc** | **Ra ngoài tạm thời** | Xin ra ngoài tạm thời | TEMP_OUT với thiết bị liên kết, lượt quét mới và lý do |
| **Ra ngoài tạm thời** | **Đang làm việc** | TEMP_IN đã xác minh | TEMP_IN với lượt quét mới, thiết bị hợp lệ và GPS/Wi-Fi đúng chi nhánh của phiên |
| **Đang làm việc** | **Vượt ranh giới (Vi phạm)** | Heartbeat báo ngoài vùng | Heartbeat đang bật và điện thoại ngoài vùng của chi nhánh |
| **Vượt ranh giới (Vi phạm)** | **Đang làm việc** | Quay lại vùng làm việc | HeartbeatBackInsideBranch |
| **Đang làm việc** | **Đã kết thúc ca** | Check-out thành công | CheckOutVerified(sessionId) -> StopMonitoring && UnlockNextSplitShift |
| **Đang làm việc** | **Chờ giải trình công** | Quên Check-out (tự đóng ca) | Đến giờ tự đóng ca |
| **Chờ giải trình công** | **Đã kết thúc ca** | Check-out đến trong hạn, bảng công còn sửa được | Check-out hợp lệ trong hạn 24 giờ từ giờ kết thúc ca theo lịch. Ghi giờ quét và bỏ trạng thái chờ giải trình. |
| **Chờ giải trình công** | **Chờ giải trình công** | Check-out đến trong hạn, bảng công đã duyệt điều chỉnh hoặc đã chốt | Tự chuyển lượt check-out cho quản lý xem xét. Nhân viên thực hiện check-out như bình thường. |
| **Chờ giải trình công** | **Đã kết thúc ca** | Quản lý duyệt giải trình | ManagerApprovedCorrection && AuditLogRecorded |

## 4. Active Rules vs Disabled Packs (Anti-Context-Rot)
| Pack / Profile | Trạng Thái | Ghi Chú / Lý Do |
| :--- | :---: | :--- |
| `00-CORE_PRINCIPLES.md` | ✅ **BẬT** | Hiến chương lõi bắt buộc cho 100% dự án |
| `domains/backend-architecture.md` | ✅ **BẬT** | Domain Pack đang áp dụng |
| `domains/security-and-auth.md` | ✅ **BẬT** | Domain Pack đang áp dụng |
| `domains/frontend-architecture.md` | ✅ **BẬT** | Domain Pack đang áp dụng |
| `domains/local-first-mobile.md` | ✅ **BẬT** | Domain Pack đang áp dụng |
| `domains/testing-and-quality.md` | ✅ **BẬT** | Domain Pack đang áp dụng |
| `profiles/backend-java-spring.md` | ✅ **BẬT** | Tech Stack Profile đang áp dụng |
| `profiles/frontend-react-ts.md` | ✅ **BẬT** | Tech Stack Profile đang áp dụng |
| `profiles/mobile-local-first.md` | ✅ **BẬT** | Tech Stack Profile đang áp dụng |
| `domains/devops-deployment.md` | ⬜ TẮT | Đồ án môn học: chỉ cần đóng gói Docker Compose chạy local để demo, không deploy Production/K8s/Cloud. |
| `domains/distributed-microservices.md` | ⬜ TẮT | Strict Gate: Dự án ở Level 2 (50-500 CCU), bắt buộc dùng Modular Monolith khóa biên contracts/ để giữ ACID và tối ưu chi phí vận hành. |
| `domains/event-sourcing-cqrs.md` | ⬜ TẮT | PostgreSQL ACID kết hợp bảng audit_logs bất biến 6 trường đã đáp ứng đủ yêu cầu kiểm toán công/lương. |
| `domains/rule-engine.md` | ⬜ TẮT | Chính sách lương (MONTHLY_FIXED vs HOURLY_SHIFT) và BreakPolicy xử lý bằng Strategy Pattern trong domain, chưa cần DSL Rule Engine động. |
| `domains/ai-and-resilience.md` | ⬜ TẮT | Chưa tích hợp LLM/GenAI; Face Matching 1:1 cô lập sau BiometricVerificationPort. |
| `domains/data-streaming-architecture.md` | ⬜ TẮT | Chưa có nhu cầu Data Lakehouse hay Kafka Streaming ở quy mô 50-500 CCU. |
| `domains/serverless-edge.md` | ⬜ TẮT | Đồ án môn học chỉ đóng gói Docker chạy local. |

## 5. Dev-to-Prod CI/CD Quality Gates & Evolution Triggers
```mermaid
flowchart LR
  Dev["Local Dev"]
  G1["1. Backend: mvn test + ArchUnit (khóa ranh giới modules/*/internal)"]
  Dev --> G1
  G2["2. Mobile Android: ./gradlew testDebugUnitTest (Zero-Trash, Release Log NONE, EncryptedSharedPreferences)"]
  G1 --> G2
  G3["3. Web Admin: npm run lint + typecheck"]
  G2 --> G3
  G4["4. Docker Packaging: docker compose build (đóng gói chạy local/demo đồ án)"]
  G3 --> G4
  Prod["Production & Observability"]
  G4 --> Prod
```

### 📈 Evolution Triggers (Khi nào cần nâng cấp kiến trúc?)
* Nhu cầu hỗ trợ iPhone (iOS) chiếm > 30% nhân sự -> Bổ sung client iOS/Flutter dùng chung bộ REST API v1
* CCU > 500 hoặc > 500 chi nhánh check-in dồn lúc 08:00 -> Nâng lên Level 3 (Async Queue cho Face Matching & Payroll Batch)
* Cần mở rộng độc lập Biometrics Engine tải GPU cao -> Lập ADR tách module biometrics thành service riêng
