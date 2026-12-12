# SmartAttendance v2 — Unified Office & Coffee Shop Workforce Platform

> **Kiến trúc:** Level 2 Modular Monolith (Risk-Hardened) · **Multi-Tenant & Multi-Branch**  
> **Đối tượng phục vụ:** Công ty/SME (Full-time lương tháng, nghỉ trưa `FIXED_WINDOW`) & Chuỗi Quán Cafe 1–10 chi nhánh (Part-time ca gãy 4h–6h lương giờ, nghỉ xoay ca `FLEXIBLE_DURATION`, ca đêm qua 00:00).

## Cấu Trúc Monorepo
* [`AGENTS.md`](./AGENTS.md) & [`docs/rules/`](./docs/rules/) — Bộ quy chuẩn kiến trúc tinh gọn (`d:\software-rule` V3.0.0).
* [`docs/architecture-blueprint.html`](./docs/architecture-blueprint.html) & [`docs/ARCHITECTURE_MAP.md`](./docs/ARCHITECTURE_MAP.md) — **5 sơ đồ trực quan** (Modules, Workflows, State Machine, Rules, CI Gates).
* [`docs/BUSINESS_MODULES.md`](./docs/BUSINESS_MODULES.md) — Đặc tả nghiệp vụ Greenfield (`FR/BR/TC`).
* [`docs/DATABASE_ERD.md`](./docs/DATABASE_ERD.md) — Thiết kế ERD & PostgreSQL 16 Multi-Tenant.
* [`docs/API_CONTRACTS.md`](./docs/API_CONTRACTS.md) — Hợp đồng REST API v1, Error Codes & Offline Sync.
* [`docs/TEAM_MODULE_SPLIT.md`](./docs/TEAM_MODULE_SPLIT.md) — Phân chia module, bảng DB & lộ trình tích hợp cho **3 thành viên (M1, M2, M3)**.
* [`docs/MEMBER_1_TRACKING.md`](./docs/MEMBER_1_TRACKING.md) — Nhật ký & bảng theo dõi code chi tiết của riêng **Member 1 (`mobile/`)**.
* [**Figma Design — SmartAttendance Mobile UI**](https://www.figma.com/design/ZJSXuEmh52Jt6QjyICg0GP/SmartAttendance-%E2%80%94-Mobile-UI--Phase-1-Core-?node-id=5-52&t=OYPe4NZ049jpIbD5-0) — Bản thiết kế UI chính thức (Design System Zinc + Teal, Core Screens 01–07, HR & Manager).
* [`docs/adr/ADR-001-architecture-and-stack.md`](./docs/adr/ADR-001-architecture-and-stack.md) — Quyết định kiến trúc & Tech Stack.
* `backend/` — **Java 17 / Spring Boot 3 Modular Monolith** (7 bounded modules + Flyway PostgreSQL).
* `web-admin/` — **Next.js / React TypeScript** (Trang quản trị cho Chủ quán Cafe & HR: Xếp ca tuần, Chi nhánh, Duyệt giải trình, Xuất lương).
* `mobile/` — **Android Native Java 17** (Mở bằng Android Studio — Offline-First, 3-Factor Check-In, GPS 4 tầng, Wi-Fi BSSID, MLKit Face).
* `infra/` — **Docker Compose** (PostgreSQL 16 + Redis 7 + Adminer).

## Đóng Gói & Chạy Demo Đồ Án Bằng Docker (Local)
```powershell
cd infra
Copy-Item .env.example .env
# Demo giao diện với backend dev-stub mặc định
docker compose up --build -d
```
Để chạy luồng sinh trắc thật, đặt `BACKEND_PROFILE=default` và `APP_BIOMETRICS_ENABLED=true` trong cấu hình Compose. Cấp `APP_BIOMETRICS_KEY_ID` và `APP_BIOMETRICS_KEYS` qua cấu hình bí mật, sau đó chạy lại `docker compose up --build -d`. Đăng ký và xác minh trên điện thoại cần adapter M2 cho JWT, khóa công khai của thiết bị và audit. [Điều kiện tích hợp và cấu hình keyring](docs/MEMBER_3_TRACKING.md#4-cấu-hình-và-phần-còn-phụ-thuộc)

*(Dự án là đồ án môn học nên chỉ cần đóng gói Docker Compose để demo local, không cấu hình K8s/Cloud Deploy production.)*
