# ADR-001: Kiến Trúc Modular Monolith & Tech Stack Cho SmartAttendance v2

> **Status:** Accepted · **Date:** 2026-12-03 · **Level:** Level 2 (Risk-Hardened)

## 1. Context (Bối Cảnh)
Phiên bản v1 (`d:\smart-attendence`) chỉ là một mảnh Android Client (Member 1) tách rời theo mô hình đồ án 3 thành viên, thiếu Multi-Tenant/Multi-Branch, thiếu Web Admin xếp ca/tính lương, thiếu Face Matching 1:1 và bị neo vào ca hành chính theo `dd/MM/yyyy`. Phiên bản v2 được khởi tạo Greenfield nhằm phục vụ đồng thời **Công ty/SME** (Full-time lương tháng) và **Quán Cafe 1–10 chi nhánh** (Full-time + Part-time ca gãy 4h–6h lương giờ + ca đêm qua 00:00) ở quy mô **50–500 CCU**.

## 2. Decision (Quyết Định)
1. **Backend (`backend/`):** **Java 17+ / Spring Boot 3 Modular Monolith** gồm 7 bounded modules (`identity_tenant`, `biometrics`, `scheduling`, `attendance`, `requests_approvals`, `payroll`, `audit_notifications`), khóa ranh giới bằng `contracts/` vs `internal/` (ép tự động bằng ArchUnit) và dùng **PostgreSQL 16 + Flyway**.
2. **Web Admin (`web-admin/`):** **React / Next.js (TypeScript)** dành cho Chủ quán, HR và Quản lý để xếp ca tuần (Roster), quản lý chi nhánh, duyệt giải trình và xuất bảng lương Excel/PDF.
3. **Mobile App (`mobile/`):** **Android Native (Java 17 trong Android Studio)** theo Clean Architecture + MVVM + Room DB + WorkManager + MLKit, đồng bộ ngôn ngữ Java với Backend và tối ưu kiểm soát phần cứng sâu (GPS 4 tầng, Wi-Fi BSSID, Foreground Service).
4. **Deployment (`infra/`):** Docker Compose (PostgreSQL 16 + Redis + Adminer) cho dev/VPS/Cloud.

## 3. Alternatives Considered (Các Phương Án Đã Cân Nhắc)
* **Microservices tách riêng 3–5 service:** Bị loại theo *Strict Gate* (`00-CORE §0.1`) — ở mức 50–500 CCU, Microservices gây tăng độ phức tạp vận hành, mất ACID transaction khi chốt công/lương.
* **Flutter (Dart) cho Mobile:** Có lợi thế chạy cả iOS + Android từ đầu, nhưng tăng chi phí học Dart/Flutter SDK và phức tạp hóa tầng native hardware (Wi-Fi BSSID / Foreground Service / Doze Mode). Đã chốt giữ Android Native Java ở v2.0 và mở iOS/Flutter ở v2.1 dùng chung REST API v1.

## 4. Consequences (Hệ Quả & Trade-offs)
* **Tích cực:** 1 ngôn ngữ Java xuyên suốt Backend & Android; tái sử dụng nhanh các thuật toán phòng thủ đã kiểm chứng từ v1 (Haversine, Fake GPS 4 tầng, FIFO Offline Sync); ACID trọn vẹn trên 1 PostgreSQL DB.
* **Đánh đổi:** Bản v2.0 chưa chạy trên iPhone (iOS) — cần thiết kế REST API v1 hoàn toàn platform-agnostic để client iOS v2.1 cắm vào không phải sửa Backend.

## 5. Compliance & Verification (Kiểm Chứng)
* ArchUnit test chặn import xuyên `modules/*/internal/`.
* Flyway migration + Testcontainers PostgreSQL kiểm chứng Multi-Tenant Isolation & Optimistic Locking.
* Android Unit Test (`gradlew testDebugUnitTest`) kiểm chứng 3-factor, Zero-Trash, FIFO Offline Queue, Multi-Shift & Night-Shift.

## 6. Evolution Triggers (Khi Nào Xem Xét Lại?)
* Khách hàng yêu cầu iPhone (iOS) chiếm > 30% nhân sự → Khởi tạo `mobile-ios/` hoặc `mobile-flutter/` dùng chung `/api/v1`.
* Lưu lượng check-in đồng thời lúc 08:00 vượt `500 CCU` → Bổ sung Message Queue cho Face Matching & Payroll Batch (Level 3).
