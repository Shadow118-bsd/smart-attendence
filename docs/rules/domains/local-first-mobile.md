# DOMAIN PACK: LOCAL-FIRST, OFFLINE-FIRST & MOBILE ARCHITECTURE *(Conditional — Mobile & Offline-Capable Apps)*

> **Status:** Active Conditional Domain Pack (V3.0.0 — Tech-Agnostic Local-First & Mobile Rules)  
> **Strict Activation Gate:** **CHỈ NẠP** cho ứng dụng Mobile Native/Cross-Platform (iOS/Android) hoặc ứng dụng Web/Desktop yêu cầu vận hành **Offline-First / Local-First** và cộng tác thời gian thực.  
> **Base Constitution & Cross-References (Single Home Rule):**
> * Unidirectional UI, 4-Tier State, Optimistic Rollback & ETag → [frontend-architecture.md](./frontend-architecture.md)
> * AuthN/Refresh Token Rotation & Encryption at Rest → [security-and-auth.md](./security-and-auth.md)
> * API Versioning & Deprecation → [backend-architecture.md §24](./backend-architecture.md)

---

## L1. Local-First Embedded Storage & Multi-Hop Local Migrations (`REQ-MOB-01`)

* **Cơ Sở Dữ Liệu Cục Bộ Là Nguồn Đọc Chính (Zero-Latency Local Reads):** Giao diện đọc trực tiếp từ kho dữ liệu nhúng trên thiết bị (Embedded Relational/Document Store) để đạt phản hồi tức thì (< 16ms) và hoạt động trọn vẹn khi mất mạng; mọi đồng bộ với máy chủ diễn ra bất đồng bộ ở tầng nền.
* **Cô Lập Luồng Giao Diện (Off-Main-Thread I/O):** **Cấm** chạy truy vấn nặng, giải nén dữ liệu lớn hoặc chạy migration lược đồ trên luồng giao diện chính (UI/Main Thread); toàn bộ tác vụ lưu trữ và đồng bộ phải đẩy sang **Worker / Background Thread** chuyên biệt.
* **Migration Cục Bộ Nhiều Bước An Toàn (Multi-Hop Local Migrations):** Khác với Backend chỉ nâng cấp 1 lần, người dùng Mobile/Local-First có thể nhảy cóc từ phiên bản cũ `v1.2` lên thẳng `v2.5`. Mọi tệp migration cục bộ phải đánh số tuần tự, mang tính **Idempotent**, chạy trong giao dịch nguyên tử và có bài test nâng cấp liên phiên bản.

| Failure Mode / Anti-Pattern | Cơ Chế Phòng Thủ Bắt Buộc |
| :--- | :--- |
| **UI Thread Blocking / ANR:** Chạy truy vấn lớn hoặc migration trên Main Thread làm khung hình bị khựng hoặc hệ điều hành bắn lỗi *Application Not Responding*. | Đẩy toàn bộ DB I/O, mã hóa và đồng bộ sang **Background/Worker Thread**; giới hạn kích thước trang đọc (pagination). |
| **Broken Multi-Hop Local Schema Upgrade:** Xóa/gộp file migration cũ khiến người dùng lâu ngày không mở app bị crash ngay khi vừa cập nhật phiên bản mới. | Giữ nguyên chuỗi migration tuần tự từ phiên bản đang hỗ trợ tối thiểu và chạy test nâng cấp đa phiên bản trong CI. |

---

## L2. Sync Engine, Offline Mutation Outbox & Delta Sync (`REQ-MOB-02`)

* **Hàng Đợi Ghi Bền Vững Trên Thiết Bị (Local Mutation Outbox):** Mọi thao tác ghi khi offline được ghi ngay vào DB cục bộ (phản hồi UI tức thì) và xếp vào **Outbox bền vững** (sống sót qua việc tắt app/khởi động lại máy). Mỗi mục trong Outbox bắt buộc gắn **Idempotency Key (Client-Generated UUID)** để máy chủ khử trùng lặp khi mạng đứt giữa lúc nhận phản hồi.
* **Đồng Bộ Chênh Lệch (Delta Sync & Cursor Checkpointing):** **Cấm** tải lại toàn bộ cơ sở dữ liệu mỗi lần mở app hoặc có mạng lại. Giao thức đồng bộ phải truyền đúng phần chênh lệch kể từ mốc vị trí (`cursor` / `checkpoint` / `lsn`) cuối cùng, có nén payload và hỗ trợ tiếp tục khi đứt quãng (*resumable sync*).
* **Chống Bão Thử Lại (Network-Aware Backoff & Coalescing):** Chỉ kích hoạt đồng bộ khi thiết bị thực sự có kết nối mạng ổn định; áp dụng *Exponential Backoff + Jitter* khi máy chủ lỗi và gom nhiều thay đổi liên tiếp trên cùng 1 bản ghi thành ít gói tin hơn.

| Failure Mode / Anti-Pattern | Cơ Chế Phòng Thủ Bắt Buộc |
| :--- | :--- |
| **Duplicate Offline Writes:** Gửi lệnh tạo đơn hàng thành công nhưng mất mạng trước khi nhận `200 OK` → Outbox gửi lại tạo ra 2 đơn hàng trùng lặp. | Bắt buộc sinh **Client-Side Idempotency Key** cho mọi thao tác trong Local Outbox và kiểm tra idempotency ở phía Server. |
| **Full-Dataset Re-download Storm:** Mỗi lần app mở lại từ nền đều kéo lại hàng chục MB dữ liệu, gây cạn pin, tốn 4G và quá tải Backend. | Áp dụng **Delta Sync** dựa trên cursor/checkpoint cục bộ + phân trang theo vùng dữ liệu (shape/subset sync). |

---

## L3. Conflict Resolution, Hybrid Logical Clocks & CRDTs (`REQ-MOB-03`)

* **Chọn Đúng Chiến Lược Giải Quyết Xung Đột Theo Miền Dữ Liệu:** Không áp dụng mù quáng *Last-Write-Wins (LWW)* ở cấp toàn bộ bản ghi:
  1. **CRDTs (Conflict-Free Replicated Data Types):** Bắt buộc cho tài liệu cộng tác, văn bản giàu định dạng (Rich Text), danh sách sắp thứ tự hoặc cấu trúc cây nhiều người sửa offline đồng thời; bật **Shallow Snapshot / Compaction** định kỳ để tránh phình lịch sử CRDT.
  2. **Field-Level Merge + Hybrid Logical Clock (HLC) / Server Revision:** Cho biểu mẫu dữ liệu cấu trúc (2 thiết bị sửa 2 trường độc lập thì gộp tự động mà không mất trường nào).
  3. **Domain-Aware Conflict UI:** Cho dữ liệu nghiệp vụ nhạy cảm (tồn kho, số dư, trạng thái đơn hàng) — giữ cả 2 phiên bản hoặc báo xung đột tường minh để người dùng/luật nghiệp vụ phân xử.
* **Cấm Tin Tưởng Đồng Hồ Thiết Bị (Anti-Clock-Skew):** Đồng hồ máy người dùng có thể bị chỉnh sai hàng giờ hoặc sai múi giờ; không bao giờ dùng `device_timestamp` thuần để quyết định bản ghi nào thắng khi xung đột — phải dùng **Server Sequence/Revision** hoặc **Hybrid Logical Clock (HLC)**.

| Failure Mode / Anti-Pattern | Cơ Chế Phòng Thủ Bắt Buộc |
| :--- | :--- |
| **Silent Data Loss (Blind Record-Level LWW):** Thiết bị A sửa địa chỉ, thiết bị B sửa số điện thoại lúc offline → thiết bị sync sau ghi đè xóa mất thay đổi của thiết bị kia. | Dùng **Field-Level Merge**, **CRDT** (cho tài liệu cộng tác) hoặc phát hiện xung đột theo revision kèm UI xử lý tường minh. |
| **Clock Skew Corruption:** Một thiết bị bị chỉnh đồng hồ chạy trước 1 ngày luôn thắng mọi phép gộp LWW và ghi đè toàn bộ thay đổi mới hơn từ các máy khác. | Dùng **Hybrid Logical Clock (HLC)** hoặc **Server-Assigned Monotonic Version** thay cho đồng hồ cục bộ. |

---

## L4. Mobile Security, Hardware Keystore & Native OAuth2 (`REQ-MOB-04`)

*(Mở rộng từ chuẩn bảo mật nền tại [security-and-auth.md](./security-and-auth.md))*

* **Bảo Vệ Kho Khóa Phần Cứng & Mã Hóa DB Cục Bộ:** **Cấm** lưu Access/Refresh Token, khóa mã hóa hoặc dữ liệu nhạy cảm dạng văn bản thô trong kho lưu trữ thông thường (Preferences/LocalStorage/SharedPreferences). Bắt buộc lưu khóa trong **Hardware-Backed Keystore / Keychain**, sử dụng thư viện mật mã đã kiểm chứng (không tự viết crypto) và bật **Mã Hóa Toàn Bộ Cơ Sở Dữ Liệu Cục Bộ (Full-DB Encryption)** nếu chứa PII/dữ liệu tài chính.
* **Native OAuth 2.0 Chuẩn Hệ Thống (Cấm Embedded WebView):** Mọi luồng đăng nhập OAuth 2.0 / OIDC trên ứng dụng Native bắt buộc dùng **System Browser / Custom Tabs + PKCE** (theo chuẩn RFC 8252). **Cấm tuyệt đối** nhúng `WebView` nội bộ cho đăng nhập bên thứ ba vì ứng dụng chủ có thể đọc trộm mật khẩu và mất chia sẻ phiên SSO hệ thống.
* **Bảo Vệ Kênh Truyền & Bản Nháp Khi Hết Hạn Token Offline:** Cân nhắc **Certificate Pinning** (kèm khóa dự phòng / backup pin tránh khóa cứng app khi xoay chứng chỉ) cho ứng dụng rủi ro tài chính cao. Khi Token hết hạn trong lúc người dùng đang **Offline**, **cấm tự động logout và xóa sạch dữ liệu chưa đồng bộ** — phải khóa phiên tương tác mạng, giữ nguyên Local Outbox đã mã hóa và tiếp tục đẩy lên sau khi người dùng xác thực lại.

| Failure Mode / Anti-Pattern | Cơ Chế Phòng Thủ Bắt Buộc |
| :--- | :--- |
| **Plaintext Token/DB & Embedded WebView Auth:** Máy bị root/backup đọc sạch token + dữ liệu SQLite cục bộ, hoặc bị giả mạo màn hình đăng nhập WebView. | Lưu khóa ở **Hardware Keychain/Keystore**, bật **Full-DB Encryption**, và bắt buộc dùng **System Browser + PKCE** cho OAuth2 Native. |
| **Offline Token Expiry Data Wipe:** Người dùng đi công tác nhập 50 bản ghi offline, token hết hạn → app đẩy về màn login và xóa sạch DB cục bộ làm mất toàn bộ công sức. | Tách biệt trạng thái hết hạn phiên mạng khỏi dữ liệu nháp cục bộ; giữ nguyên Outbox đã mã hóa cho đến khi re-auth và sync hoàn tất. |

---

## L5. App Lifecycle, Safe Deep Linking & Store Backward Compatibility (`REQ-MOB-05`)

* **Sống Sót Qua Process Death & Background Kill:** Hệ điều hành di động có thể giết tiến trình nền bất cứ lúc nào để giải phóng RAM. Mọi trạng thái điều hướng/biểu mẫu đang dở phải hỗ trợ **State Restoration**, và tác vụ đồng bộ nền phải giao cho **OS Background Scheduler** có ràng buộc pin/mạng thay vì tự giữ dịch vụ chạy ngầm vô hạn.
* **Kiểm Soát Deep Link An Toàn (Verified App/Universal Links):** Mọi đường dẫn sâu (Deep Link / Universal Link / App Link) đi vào ứng dụng phải được xem là **dữ liệu không tin cậy từ bên ngoài**: bắt buộc xác thực chữ ký miền (domain verification), validate toàn bộ tham số và đi qua **Auth/Permission Guard** trước khi mở màn hình đích.
* **Tương Thích Ngược Nhiều Phiên Bản Store (Multi-Version App Support):** Người dùng không cập nhật ứng dụng ngay lập tức. Backend phải duy trì tương thích ngược tối thiểu cho cửa sổ các phiên bản App đang hoạt động (theo [backend-architecture.md §24](./backend-architecture.md)), và App phải có cơ chế **Minimum Supported Version Gate** (hiển thị màn hình yêu cầu cập nhật mềm/cứng chỉ khi có lỗ hổng bảo mật nghiêm trọng hoặc thay đổi không thể tương thích).

| Failure Mode / Anti-Pattern | Cơ Chế Phòng Thủ Bắt Buộc |
| :--- | :--- |
| **Forced-Break Old App Versions:** Backend đổi cấu trúc JSON làm 30% người dùng đang chạy bản App 2 tháng trước bị crash hàng loạt không vào được app. | Giữ tương thích ngược API cho các bản App còn sống + tích hợp **Minimum Version Check** có kiểm soát thay vì để crash bất ngờ. |
| **Unsafe Deep Link Injection:** Kẻ tấn công gửi link `app://transfer?to=attacker&amount=999` vượt qua bước kiểm tra phiên hoặc chèn tham số độc. | Xác thực **Verified Universal/App Links**, validate schema tham số đầu vào và ép qua Auth Guard trung tâm. |

---

## L6. Mobile Performance, Memory Leak & Battery Budget (`REQ-MOB-06`)

* **Ngân Sách Hiệu Năng & Trải Nghiệm Khung Hình:** Đặt ngưỡng đo định lượng cho **Cold-Start Time**, **Frame Rate ổn định (60/120fps, tỷ lệ jank < ngưỡng)** và **Mức tiêu thụ RAM**. Tự động quét **Memory Leaks** trong quá trình phát triển và chạy benchmark hiệu năng trên thiết bị thật tầm trung (không chỉ đo trên máy cấu hình đỉnh).
* **Ngân Sách Pin & Gom Nhóm Thức Tỉnh (Battery & Radio Coalescing):** **Cấm** bật polling định kỳ liên tục (vd: mỗi 5 giây gọi API) hoặc giữ Wake-Lock kéo dài làm nóng máy và cạn pin. Sử dụng Push Notification / Persistent Stream khi ở foreground và gom nhóm tác vụ đồng bộ nền qua OS Scheduler khi ở background.
* **Kiểm Thử Hỗn Loạn Thực Chiến (Airplane Mode & Process Kill Testing):** Mọi luồng cốt lõi của ứng dụng Offline-First phải được kiểm thử trong điều kiện **mất mạng hoàn toàn (Airplane Mode)**, **mạng chập chờn (3G/packet loss)** và **bị hệ điều hành giết tiến trình giữa chừng**.

| Failure Mode / Anti-Pattern | Cơ Chế Phòng Thủ Bắt Buộc |
| :--- | :--- |
| **Battery Drain & Wake-Lock Storm:** Bắn request polling liên tục khi mất mạng hoặc giữ CPU/GPS thức liên tục làm người dùng gỡ cài đặt ứng dụng. | Dùng OS Background Scheduler có điều kiện mạng/pin, Exponential Backoff và phân tích biểu đồ tiêu thụ pin trước khi phát hành lớn. |
| **Silent Memory Leaks & Online-Only Testing:** Rò rỉ tham chiếu màn hình/listener làm app crash OOM sau 15 phút dùng, hoặc chỉ test online trên Simulator. | Tích hợp phát hiện **Memory Leak tự động** ở bản debug + bổ sung kịch bản kiểm thử **Airplane Mode & Process Death** trong bộ test. |

---

## 📊 Ma Trận Áp Dụng Theo Complexity Level (Conditional Local-First / Mobile)

| Mã Quy Tắc | Level 1–2 (Standard Mobile / Basic Offline Cache) | Level 3 (Offline-First Production App) | Level 4 (Collaborative Local-First / Regulated Mobile) |
| :--- | :--- | :--- | :--- |
| **`REQ-MOB-01` Storage** | Embedded DB/Cache + Off-Main-Thread | + Multi-Hop Migration Tests + Pagination | + WASM/OPFS hoặc Encrypted Embedded Engine tối ưu |
| **`REQ-MOB-02` Sync** | Offline Read Cache + Basic Retry Queue | + Persistent Local Outbox + Idempotency Key + Delta Sync | + E2EE Sync Engine + Resumable Subset Sync |
| **`REQ-MOB-03` Conflicts** | Server-Authoritative Revision Check | + Field-Level Merge + HLC / Conflict UI | + Full CRDTs (Text/Tree) + Shallow Snapshots |
| **`REQ-MOB-04` Security** | Hardware Keychain/Keystore + System Browser OAuth2 | + OWASP MASVS Checklist + Safe Offline Expiry | + Full-DB Encryption + Cert Pinning (Backup Pins) + MASTG Audit |
| **`REQ-MOB-05` Lifecycle** | State Restoration + Deep Link Validation | + OS Background Scheduler + Min-Version Gate | + Strict Multi-Version API Compat + Automated Store Release |
| **`REQ-MOB-06` Perf/Bat** | Crash/ANR Telemetry + Cold-Start Check | + Automated Memory Leak Detection + Airplane-Mode Tests | + Automated FPS/RAM Device Benchmark + Battery Profiling CI |

---

## ✅ Checklist Nghiệm Thu Nhanh (Local-First & Mobile)

- [ ] **`REQ-MOB-01`:** Toàn bộ DB I/O và migration chạy ngoài UI/Main Thread; có test nâng cấp Multi-Hop từ phiên bản cũ?
- [ ] **`REQ-MOB-02`:** Ghi offline đi qua Local Outbox bền vững kèm Client Idempotency Key; đồng bộ dùng **Delta Sync** thay vì tải lại toàn bộ?
- [ ] **`REQ-MOB-03`:** Không dùng đồng hồ máy user để phân thắng thua xung đột; chọn đúng chiến lược (CRDT / Field-Merge + HLC / Conflict UI)?
- [ ] **`REQ-MOB-04`:** Token/Key lưu ở Hardware Keychain/Keystore; OAuth2 dùng System Browser + PKCE (0 Embedded WebView); hết hạn token offline không xóa bản nháp?
- [ ] **`REQ-MOB-05`:** Deep Link qua xác thực & Auth Guard; hỗ trợ State Restoration khi Process Death và tương thích ngược các bản App đang hoạt động?
- [ ] **`REQ-MOB-06`:** Đã kiểm tra Memory Leaks, không có Polling/Wake-Lock Storm gây hao pin, và đã test luồng chính trong **Airplane Mode**?
