# AGENTS BOOTSTRAP — SmartAttendance v2 — Công Ty & Quán Cafe

> **Complexity Level:** Level 2  
> **Active Risk Gateways:** Financial, PII & Biometrics Security (Bảng lương Payslip, Face Embedding 1:1, GPS, JWT/Refresh Token, Multi-Tenant Isolation, Audit Trail 6 trường, Zero-Trash Data), Offline-First & Anti-Spoofing Integrity (Room DB + FIFO Queue + clientSessionId + Cảnh báo Dead-Letter, Fake GPS 4 tầng, Wi-Fi BSSID đa chi nhánh, Device Binding), Peak-Hour Concurrency (Chống double check-in 08:00 & chuyển ca quán cafe, Optimistic Locking cho duyệt đơn & đổi ca)  
> **Source of Truth:** Sinh tự động từ `docs/project-blueprint.json` (chạy `--sync` để cập nhật).

## 1. Mandatory Rule Loading Order (Anti-Context-Rot)
1. 🔒 **Core Constitution (LUÔN ĐỌC):** [docs/rules/00-CORE_PRINCIPLES.md](./docs/rules/00-CORE_PRINCIPLES.md)
2. 🗺️ **Visual Architecture Map:** [docs/ARCHITECTURE_MAP.md](./docs/ARCHITECTURE_MAP.md) *(mở `docs/architecture-blueprint.html` để xem trực quan)*
3. 📋 **Business Requirements:** [docs/BUSINESS_MODULES.md](./docs/BUSINESS_MODULES.md)
4. 📐 **Project Architecture:** [docs/PROJECT_ARCHITECTURE.md](./docs/PROJECT_ARCHITECTURE.md)

### Active Domain Packs (Chỉ nạp đúng các pack dưới đây):
* [docs/rules/domains/backend-architecture.md](./docs/rules/domains/backend-architecture.md)
* [docs/rules/domains/security-and-auth.md](./docs/rules/domains/security-and-auth.md)
* [docs/rules/domains/frontend-architecture.md](./docs/rules/domains/frontend-architecture.md)
* [docs/rules/domains/local-first-mobile.md](./docs/rules/domains/local-first-mobile.md)
* [docs/rules/domains/testing-and-quality.md](./docs/rules/domains/testing-and-quality.md)

### Active Tech Profiles:
* [docs/rules/profiles/backend-java-spring.md](./docs/rules/profiles/backend-java-spring.md)
* [docs/rules/profiles/frontend-react-ts.md](./docs/rules/profiles/frontend-react-ts.md)
* [docs/rules/profiles/mobile-local-first.md](./docs/rules/profiles/mobile-local-first.md)

## 2. Hard Rules Cho AI Agent
* Tuân thủ mọi mã `REQ-*` áp dụng cho **Level 2** và các **Risk Gateways** đang bật.
* Không tự ý phá ranh giới module (`contracts/` vs internal) hoặc bỏ qua CI Quality Gates.
* Mọi quyết định phá vỡ quy chuẩn hoặc nâng cấp Level bắt buộc lập ADR theo chuẩn 6 phần.
