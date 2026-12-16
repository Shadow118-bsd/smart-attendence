# AGENTS BOOTSTRAP — SmartAttendance v2 — Công Ty & Quán Cafe

> **Complexity Level:** Level 2  
> **Active Risk Gateways:** Financial, PII & Biometrics Security (Bảng lương Payslip BLLĐ 2019 mã hóa AES-256-GCM, Sổ doanh thu chuỗi CAFE khóa cứng, Face Embedding 1:1 BYTEA + chữ ký EC P-256, GPS, JWT/Refresh Token Rotation & Reuse Detection, Multi-Tenant Isolation, Audit Log 6 trường bất biến bằng DB trigger, Zero-Trash Data), Offline-First & Anti-Spoofing Integrity (Room DB + QueueCipher + FIFO Queue + clientSessionId + hạn đồng bộ 24h + Dead-Letter Alert, Fake GPS 4 tầng, Wi-Fi BSSID đa chi nhánh, Device Binding 1:1, SFace ONNX 128-d), Peak-Hour Concurrency (Chống double check-in 08:00 & chuyển ca quán cafe, Idempotency-Key UUID, Optimistic Locking version cho work_shifts, attendance_sessions, hr_requests, payroll_runs và sổ doanh thu)  
> **Source of Truth:** Sinh tự động từ `docs/project-blueprint.json` (chạy `--sync` để cập nhật; ghi chú tay đặt trong vùng `CUSTOM_PROJECT_NOTES`).

## 1. Mandatory Rule Loading Order (Anti-Context-Rot)
1. 🔒 **Core Constitution (LUÔN ĐỌC):** [docs/rules/00-CORE_PRINCIPLES.md](./docs/rules/00-CORE_PRINCIPLES.md)
2. 🗺️ **Living Architecture Blueprint:** [docs/ARCHITECTURE_MAP.md](./docs/ARCHITECTURE_MAP.md) *(mở `docs/architecture-blueprint.html` để xem trực quan)*
3. 📋 **Business Requirements:** [docs/BUSINESS_MODULES.md](./docs/BUSINESS_MODULES.md)
4. 🗄️ **Logical Schema (DBML):** [docs/schema.dbml](./docs/schema.dbml)

### Active Domain Packs (Chỉ nạp đúng các pack dưới đây):
* [docs/rules/domains/backend-architecture.md](./docs/rules/domains/backend-architecture.md)
* [docs/rules/domains/security-and-auth.md](./docs/rules/domains/security-and-auth.md)
* [docs/rules/domains/local-first-mobile.md](./docs/rules/domains/local-first-mobile.md)
* [docs/rules/domains/testing-and-quality.md](./docs/rules/domains/testing-and-quality.md)

### Active Tech Profiles:
* [docs/rules/profiles/backend-java-spring.md](./docs/rules/profiles/backend-java-spring.md)
* [docs/rules/profiles/mobile-local-first.md](./docs/rules/profiles/mobile-local-first.md)

## 2. Active Skills & Excluded Skills (Router Lớp 1 — Tự Khóa Theo Dự Án)
* **Active Skills:** `business-analyst`, `code-reviewer`, `verification-before-completion`, `caveman-commit`, `debugger`, `git-worktree-workflow`, `receiving-code-review`, `backend-architect`, `tdd`, `database-architect`, `graphify`, `unslop`, `senior-frontend`, `lucian-uxui`, `api-security-audit`
* **Excluded / Do NOT auto-trigger:** ponytail (Level 2–4 áp chuẩn tầng kiến trúc, chỉ bật cho script/hotfix khi yêu cầu)
* **Excluded / Do NOT auto-trigger:** supabase-schema-architect (không dùng Supabase)
* **Orchestrator chuẩn (5 cổng):** `D:\agents\agents\.agents\context\skill-playbook.md` · **Intent Router Lớp 2:** `D:\agents\agents\.agents\RULES.md`

## 3. Mandatory 5-Step Workflow (KHÔNG nhảy thẳng vào viết code!)
1. **Clarify & Trace:** Xác định mã `FR-xxx` / `BR-xxx` trong `docs/BUSINESS_MODULES.md`; hỏi lại nếu yêu cầu mơ hồ.
2. **Contract & Plan First:** Xác nhận thay đổi API/Module/Data Contract (và duyệt `preview.html` nếu là UI mới) trước khi sửa mã nguồn.
3. **Disciplined Implementation:** Ưu tiên tái sử dụng *Codebase → Stdlib/Platform → Dep sẵn có*; code đúng ranh giới module và gắn `// Implements: BR-xxx`.
4. **Verify & Test:** Viết Unit/Integration Test (gồm negative/boundary/IDOR cases) và chạy bắt buộc: `typecheck`, `lint`, `arch:check`, `test` (và browser audit nếu có UI).
5. **DoD & Docs-as-Code:** Khi đổi cấu trúc/module/ERD/contract, cập nhật `docs/project-blueprint.json` rồi chạy `bootstrap.py --sync` trong cùng PR (cấm sửa tay `ARCHITECTURE_MAP.md` / `architecture-blueprint.html`).

## 4. Top 6 Veto Rules (CẤM TUYỆT ĐỐI)
1. ❌ **Cấm chọc lén nội bộ module khác** — chỉ giao tiếp qua `contracts/`.
2. ❌ **Cấm SQL `JOIN` / ghi chéo bảng DB** thuộc quyền sở hữu của module khác.
3. ❌ **Cấm rò rỉ ORM/Domain Entity ra API** — luôn dùng Strict Allow-list Input DTO và Response DTO tối thiểu.
4. ❌ **Cấm tự `new` Infrastructure trong Core** hoặc giữ DB Transaction mở khi gọi External HTTP API / gửi email.
5. ❌ **Cấm hardcode secret/API key**, cấm tắt linter/test để pass build, cấm nuốt lỗi hoặc lộ stack trace trên Production.
6. ❌ **Cấm sửa kiến trúc trái quy tắc `MUST` của Level 2 mà không có ADR** được phê duyệt.

## 5. Evidence-Based Review & Audit Output Format
* `[Severity: Critical/High/Medium] | [Rule: REQ-xxx / CWE-xxx] | [Evidence: file:line] → [Concrete Remediation]`

## 6. UI Surfaces & Styling Baseline
* **Surface `mobile_android` (`bottom-tab-mobile-offline`):** Login / Org Onboarding / Join By Invite (1h), Check-in 3-Factor (SFace ONNX + EC P-256) & E-Ticket, Weekly Shift & Swap, Requests, Violations & 48h Corrections, Timesheets & Payslips (Dual-Mode), Directory & Profile (Read-Only Hourly Rate), Admin Hub (Role-Based Dashboard, Branches, Users & Invites, Split Roster, Work Hours Analytics, Payroll 3-Step LOCKED->PAID, Revenue Charts 3-Tier & Labor Cost, Audit Logs)

<!-- CUSTOM_PROJECT_NOTES_START -->
<!-- Ghi chú riêng của dự án đặt giữa 2 thẻ này sẽ được giữ nguyên khi chạy bootstrap.py --sync -->
<!-- CUSTOM_PROJECT_NOTES_END -->
