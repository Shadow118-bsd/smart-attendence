# PROJECT ARCHITECTURE BLUEPRINT (BẢN VẼ 1 TRANG CỦA DỰ ÁN)

> **Cách dùng:** Copy file này sang dự án mới thành `docs/ARCHITECTURE.md`. Mọi khẳng định về file/module trong tài liệu này nên gắn đường dẫn thật (`path:line`); mục chưa triển khai ghi rõ `> Not Found` để tránh lệch với mã nguồn.

---

## 1. Phân Hạng & Cổng Rủi Ro Đang Kích Hoạt
* **Complexity Level:** `Level <1 | 2 | 3 | 4>` *(đối chiếu `00-CORE §0.1`)*
* **Active Risk Override Gateways:**
  * `[ ]` **Financial / PII:** ACID Transaction, ABAC/IDOR, Encryption at Rest, Immutable Audit Log.
  * `[ ]` **High Concurrency (`CCU >= 500` / `TPS >= 100`):** Connection Pool, Atomic/Optimistic Locking, Cursor Pagination, Queue.
  * `[ ]` **Critical Webhook:** HMAC Signature + Timestamp, Race-free Idempotency Key (Primary DB).
  * `[ ]` **AI / LLM:** 4 điểm chặn Guardrails (Input, Output 2 lớp, Tool Least Privilege, Safe Fallback).

## 2. Sơ Đồ Tổng Quan Hệ Thống (System Context & Containers)
```text
[Client: Web / Mobile] ──(HTTPS/JSON)──> [API Server: <Tech Stack>]
                                                ├──> [Primary DB: <PostgreSQL>]
                                                ├──> [Cache/Queue: <Redis/BullMQ> (nếu có)]
                                                └──> [External APIs: <Payment / AI / Mail>]
```

## 3. Bản Đồ Module & Quyền Sở Hữu Dữ Liệu (Module & DB Ownership)
*(Quy tắc: Mỗi bảng DB chỉ thuộc 1 module; cấm SQL JOIN chéo bảng giữa các dòng dưới đây.)*

| Module (`src/modules/<name>`) | Trách nhiệm Chính | Bảng DB Sở hữu Độc quyền | Public `contracts/` | Owner |
| :--- | :--- | :--- | :--- | :--- |
| `<vd: identity>` | AuthN, Session, User | `users`, `sessions` | `AuthPort`, `UserSummaryDTO` | `<Tên>` |
| `<vd: order>` | Đặt hàng, vòng đời đơn | `orders`, `order_items` | `OrderQueryPort`, `OrderCreatedEvent` | `<Tên>` |

## 4. Các Luồng Quan Trọng Nhất (Key Runtime Flows)
* **Auth & Security Flow:** `<vd: Cookie HttpOnly+Secure+SameSite -> Auth Middleware -> Resource IDOR check tại Use Case>`
* **Critical Write Flow:** `<vd: POST /orders -> Zod .strict() -> UnitOfWork (Atomic Stock + Create Order + Outbox) -> Post-commit Email>`
* **Cross-Module Read Strategy:** `<vd: In-memory Contract Aggregation (batch ID) hoặc Read Model Projection>`

## 5. Bảng May Đo Quy Chuẩn (Tailoring Decisions — `00-CORE §1.3`)
| Mục / Năng lực | Thao tác (`Adopt/Adapt/Replace/Exclude/Add`) | Lý do & Tham chiếu ADR (nếu có) |
| :--- | :---: | :--- |
| Rule Engine (§14–15) | `Exclude (N/A)` | Nghiệp vụ chưa có tập luật động thay đổi thường xuyên. |
| Distributed Saga (§17.4) | `Exclude (N/A)` | Hệ thống dùng 1 PostgreSQL DB (Local ACID đủ bảo đảm). |
| `<Mục tùy chỉnh khác>` | `Adapt / Replace` | Xem `ADR-00X` |
