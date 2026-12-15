# MEMBER 2 — DETAILED CODE & PROGRESS TRACKING (SmartAttendance v2)

> **Owner:** Member 2 (Thanh Khôi) — Backend Core Platform, Multi-Tenant, Scheduling, Approvals, Audit & Web Admin  
> **Branch:** `Khoi` (synced with `origin/Develop` @ `1d1f99e`) · **Status:** Complete & Integrated with M3 (Biometrics, Attendance, Payroll)  
> **Last Updated:** 2026-12-15

---

## 1. Phạm Vi Sở Hữu Của Member 2

1. **Backend Core Platform (`backend/src/main/java/com/smartattendance/shared/`):**
   - `ApiEnvelope`, `RequestIdFilter`, `ClockConfig`, `application.yml` (Graceful Shutdown + readiness probes)
   - `error/`: `ErrorCategory`, `AppException`, `GlobalExceptionHandler` (scoped strictly to M2 + `integration`, giữ nguyên `BiometricErrors`, `AttendanceErrors`, `PayrollErrors` của M3)
   - `security/`: `AuthenticatedPrincipal`, `JwtTokenProvider` (pure Java 17 HS256), `JwtAuthenticationFilter`, `SecurityConfig` (Deny-by-Default)
2. **4 Domain Modules (`backend/src/main/java/com/smartattendance/modules/`):**
   - `identity_tenant`: Onboarding tổ chức (`OFFICE`/`CAFE`/`HYBRID`), Chi nhánh + GPS/Wi-Fi BSSID, Quản lý nhân sự & phân quyền RBAC/ABAC, Device Binding 1:1 + EC P-256 SPKI key pinning, Refresh Token Rotation & Reuse Detection, Danh bạ nội bộ.
   - `scheduling`: Mẫu ca 6 chế độ (`FIXED`, `ROTATING`, `SPLIT_SHIFT`, `MINI_SHIFT`, `OPEN_SHIFT`, `FLEXTIME`), chính sách nghỉ (`NONE`/`FIXED_WINDOW`/`FLEXIBLE_DURATION`), xếp ca hàng loạt, chống trùng ca (`BR-007`), Clopening Guard, đổi ca (`ShiftSwap` + `ShiftSwapRequestedEvent`).
   - `requests_approvals`: Đơn `LEAVE`/`OVERTIME`/`SHIFT_SWAP`/`CORRECTION`/`RESIGNATION`/`FACE_REENROLLMENT`/`LATE_CHECKOUT_REVIEW`/`LOCKED_PERIOD_ADJUSTMENT`, duyệt đơn kèm Optimistic Locking (`@Version` → `409`), Branch ABAC, đồng bộ tự động đổi ca & giải trình công & tái đăng ký khuôn mặt, quản lý tệp bằng chứng (`evidence_attachments`).
   - `audit_notifications`: Nhật ký kiểm toán 6 trường bất biến (`BR-006`, auto-redact mật khẩu/token/biometric), thông báo chống trùng (`dedupe_key`).
3. **Database Schema (`backend/src/main/resources/db/migration/V8__module2_platform_schema.sql`):**
   - Bổ sung ràng buộc toàn vẹn đa tenant (`fk_*_same_tenant`), partial unique index thiết bị 1:1 (`uq_user_devices_one_active_per_user`), bảng `shift_swaps` & `evidence_attachments`, trigger khóa bất biến `trg_audit_logs_immutable` (`BEFORE UPDATE OR DELETE ON audit_logs`).
   - Tương thích hoàn toàn với `V1..V7` (kể cả `V7__payroll.sql` của M3).
4. **Composition Root tích hợp M2 ↔ M3 (`backend/src/main/java/com/smartattendance/integration/`):**
   - `M2BiometricPlatformAdapter` → `BiometricPlatformPort`
   - `M2AttendanceContextAdapter` → `AttendanceContextPort` (bao gồm kiểm tra `PayrollQueryPort.locked(...)` trong `checkoutRequiresReview`)
   - `M2AttendanceCorrectionWorkflowAdapter` → `AttendanceCorrectionWorkflow` (bao gồm `forwardIfPeriodLocked` & `forwardIntervalIfPeriodLocked` chuyển sang `LOCKED_PERIOD_ADJUSTMENT`)
   - `M2PayrollAccessAdapter` → `PayrollAccess` (JWT + RBAC/ABAC + Device Binding)
   - `M2PayrollContextAdapter` → `PayrollContextPort` (snapshot xác định, tách chu kỳ tháng/tuần theo `MONTHLY_FIXED`/`HOURLY_SHIFT`, tính quy chuẩn BLLĐ 2019, audit & thông báo `PAYSLIP_PUBLISHED`)
   - `ManagerLivePresenceController` (`GET /api/v1/manager/live-presence`)
   - `PayrollReportController` (`GET /api/v1/payroll/reports` gọi `PayrollQueryPort.report(...)`)
   - `M2PlatformIntegrationConfiguration` + `M2PlatformIntegrationBeans` (`DeferredImportSelector` + `@ConditionalOnMissingBean` tránh xung đột bean với bài test cô lập của M3)
5. **Web Admin (`web-admin/src/`):**
   - Đủ 6 màn hình nối dữ liệu PostgreSQL thật: Tổng quan & Hiện diện + Audit Logs, Lịch phân ca tuần, Phê duyệt đơn từ, Bảng công & Lương (báo cáo, kiểm tra trước, gán chính sách lương, chốt & khóa sổ kỳ lương có `Idempotency-Key`, xuất CSV), Nhân sự & Reset thiết bị, Chi nhánh & Wi-Fi.
6. **ADR:** [ADR-001-module2-auth-jwt-and-integration.md](./04-ARCHITECTURE_DECISION_RECORDS/ADR-001-module2-auth-jwt-and-integration.md)

---

## 2. Kết Quả Kiểm Thử Sau Khi Merge `origin/Develop` (15/12/2026)

| Hạng mục | Lệnh kiểm chứng | Kết quả |
|---|---|---|
| **Backend (M2 + M3 toàn hệ thống trên PostgreSQL 16.6 thật)** | `mvn clean verify` (`V1..V8`, `M3PostgresTest`, toàn bộ M3 Payroll Postgres tests, `Module2AndM3IntegrationTest` 12 giai đoạn gồm Biometrics + Attendance + Payroll, 8 `Module2ArchitectureTest`, 6 `ModuleBoundaryArchitectureTest`, unit & `dev-stub` tests) | **127 / 127 PASS** (`0` failures, `0` errors, `0` skipped) |
| **Web Admin TypeScript & Production Build** | `npm run typecheck` && `npm run build` | **PASS** (`0` errors) |
| **SonarQube Secrets Scan** | `sonar analyze secrets backend/src web-admin/src mobile/app/src docs` | **0 secrets found** |

---

## 3. Ghi Chú Bàn Giao & Hạng Mục Chờ Thống Nhất

1. **Handoff bảo mật `docs/M2_BACKEND_SECURITY_HANDOFF.md`:** Cần xác nhận nâng phiên bản Spring Boot / thư viện trong `backend/pom.xml` (46 CVE Trivy) trước khi mở PR cuối vào `Develop`.
2. **Web Admin ESLint (`npm run lint`):** `web-admin/package.json` hiện chưa khai báo `eslint` / `eslint-config-next`; chờ thống nhất bổ sung devDependencies nếu cần kích hoạt `next lint` trên CI.
3. **Màn hình quản trị trên Android Studio:** Sau khi Thành viên 1 chốt bản `mobile/` cuối lên `Develop`, bổ sung gói quản trị tách biệt `features/admin/` theo kế hoạch để demo đầy đủ trong Android Studio.
