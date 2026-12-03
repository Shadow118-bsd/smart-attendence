# TECHNOLOGY PROFILE: LOCAL-FIRST WEB (WASM) & NATIVE MOBILE STACK

> **Status:** Active Technology Binding (Conditional Local-First & Mobile Reference Stack — 5/5 Complete)  
> **Target Ecosystem:** SQLite WASM / wa-sqlite / PGlite / DuckDB-WASM / Dexie.js / Drizzle ORM · ElectricSQL / InstantDB / Evolu · Yjs / Automerge / Loro · OWASP MASVS & MASTG · SQLCipher · Google Tink · KeychainAccess / keychain-swift · AppAuth (RFC 8252) · TrustKit · AndroidX / Architecture Samples · Swift Composable Architecture (TCA) · React Navigation / RN Screens · LeakCanary · Flashlight · Battery Historian  
> **Base Constitution:** [00-CORE_PRINCIPLES.md](../00-CORE_PRINCIPLES.md) + [local-first-mobile.md](../domains/local-first-mobile.md) + [frontend-architecture.md](../domains/frontend-architecture.md)  
> **Version:** 3.0.0

---

## 1. Stack Overview & Multi-Platform Mapping

| Local-First / Mobile Concern (`MOBILE DOMAIN`) | Technology Choice by Platform | Key Tools / Repos |
| :--- | :--- | :--- |
| **Embedded Local DB & Migrations (`REQ-MOB-01`)** | Web Local-First: **`SQLite WASM` / `wa-sqlite` (OPFS)**, **`PGlite`** (Postgres WASM), **`DuckDB-WASM`** (Local OLAP), **`Dexie.js`** (IndexedDB) + **`Drizzle ORM`** · Android: **`AndroidX Room`** | `sqlite-wasm`, `wa-sqlite`, `pglite`, `duckdb-wasm`, `Dexie.js`, `drizzle-orm`, `androidx` |
| **Sync Engine & Offline Outbox (`REQ-MOB-02`)** | Postgres Sync: **`ElectricSQL`** · Real-Time Local-First DB: **`InstantDB`** · E2EE Local-First SQLite: **`Evolu`** *(+ `TanStack Query` / `RTK`)* | `neondatabase/electric`, `instantdb/instant`, `evoluhq/evolu` |
| **Conflict Resolution & CRDTs (`REQ-MOB-03`)** | High-Perf Rust/WASM CRDTs (**`Loro`** — Fugue/Tree/Shallow Snapshot) · Mature JS (**`Yjs`**, **`Automerge`**) · HLC SQLite CRDT (**`Evolu`**) | `loro-dev/loro`, `yjs/yjs`, `automerge/automerge`, `evoluhq/evolu` |
| **Security, Keystore & Native Auth (`REQ-MOB-04`)** | Standards: **`OWASP MASVS` + `MASTG`** · Full-DB Crypto: **`SQLCipher`** · Crypto Primitives: **`Google Tink`** · iOS Keychain: **`KeychainAccess` / `keychain-swift`** · Native OAuth2 RFC 8252: **`AppAuth`** · Pinning: **`TrustKit`** | `OWASP/masvs`, `OWASP/mastg`, `sqlcipher`, `tink-crypto/tink`, `KeychainAccess`, `AppAuth-Android`, `TrustKit` |
| **Architecture, Lifecycle & Navigation (`REQ-MOB-05`)** | Android: **`AndroidX`** (`WorkManager`, `Lifecycle`, `Navigation`) + `architecture-samples` · iOS: **`Swift Composable Architecture (TCA)`** · RN: **`React Navigation` + `react-native-screens`** | `androidx`, `android/architecture-samples`, `swift-composable-architecture`, `react-navigation`, `react-native-screens` |
| **Perf, Memory Leaks & Battery (`REQ-MOB-06`)** | Android Leaks: **`LeakCanary`** · Mobile FPS/CPU/RAM Benchmark: **`Flashlight`** · Battery/Wake-Lock Analysis: **`Battery Historian`** *(+ `web-vitals`, `lighthouse-ci`)* | `square/leakcanary`, `bamlab/flashlight`, `google/battery-historian` |

---

## 2. Golden Path by Platform & Complexity Level

| Thành phần | Web Local-First (Browser / PWA / Electron) | Native Mobile (iOS Swift / Android Kotlin) | Cross-Platform (React Native) |
| :--- | :--- | :--- | :--- |
| **Local Storage & Migrations** | `SQLite WASM` / `PGlite` (OPFS trong Web Worker) hoặc `Dexie.js` + `Drizzle` | Android: `AndroidX Room` + `SQLCipher` · iOS: SQLite/GRDB + `SQLCipher` | SQLite Native + `SQLCipher` + `Drizzle` migrations |
| **Sync & CRDTs** | `ElectricSQL` / `InstantDB` / `Evolu` + `Loro`/`Yjs` (nếu có cộng tác) | Local Outbox + `WorkManager` (Android) / `BGTaskScheduler` (iOS) + `Loro` (Swift/Rust) | `ElectricSQL` / `Evolu` + `TanStack Query` persisted mutations |
| **Security & Auth** | WebAuthn / Passkey + HttpOnly Cookie / OAuth2 PKCE | `OWASP MASVS` + `Google Tink` + `KeychainAccess` + **`AppAuth` (Custom Tabs / ASWebAuthenticationSession)** + `TrustKit` | Hardware Keychain/Keystore + System Browser OAuth2 PKCE + `TrustKit` |
| **Architecture & Nav** | Unidirectional (`frontend-architecture.md`) | Android: UDF/MVI (`architecture-samples`) · iOS: **TCA (`swift-composable-architecture`)** | `react-navigation` + `react-native-screens` + Verified Universal/App Links |
| **Perf & Diagnostics** | `web-vitals` + `lighthouse-ci` | **`LeakCanary`** (debug builds) + **`Battery Historian`** + Instruments | **`Flashlight`** (FPS/CPU/RAM benchmark) + `LeakCanary` (Android) |

---

## 3. Reference Local-First Architecture Flow

```text
[UI Layer: React / SwiftUI (TCA) / Jetpack Compose (UDF)]
   │  (Zero-Latency Read: < 16ms)               ▲ (Reactive Stream / Live Query)
   ▼                                            │
[Worker / Background Thread: Local DB (SQLite WASM / PGlite / Room + SQLCipher)]
   │  (1. Ghi cục bộ + xếp vào Local Outbox kèm Client UUID Idempotency Key)
   ▼
[Sync & Conflict Layer: ElectricSQL / Evolu / InstantDB + Loro/Yjs CRDT (HLC)]
   │  (2. Delta Sync chỉ chạy khi có mạng; OS WorkManager / Backoff Coalescing)
   ▼
[Backend API (Multi-Version Compatible + Idempotency + Auth via RFC 8252 PKCE)]
```

---

## 4. Critical Implementation Patterns & Guardrails

### 4.1. Native OAuth 2.0 RFC 8252 + PKCE (`AppAuth` — Cấm Embedded WebView) (`REQ-MOB-04`)
* Trên Android dùng **`AppAuth-Android`** (tự động mở Chrome Custom Tabs + PKCE); trên iOS dùng `ASWebAuthenticationSession` (hoặc AppAuth-iOS).
* Lưu `AuthState` đã mã hóa bằng **`Google Tink`** (Android Keystore) hoặc **`KeychainAccess`** (iOS Keychain với mức truy cập `.afterFirstUnlockThisDeviceOnly` nếu cần chạy background sync).

### 4.2. Full-DB Encryption (`SQLCipher`) & Off-Main-Thread Web Worker (`REQ-MOB-01, REQ-MOB-04`)
* **Mobile:** Khóa mã hóa `SQLCipher` được sinh ngẫu nhiên 256-bit lúc khởi tạo lần đầu và lưu trong Hardware Keystore/Keychain (tuyệt đối không hardcode passphrase trong mã nguồn).
* **Web Local-First (`SQLite WASM` / `PGlite`):** Bắt buộc khởi chạy SQLite OPFS / PGlite bên trong **Web Worker** (không chạy trên main browser thread) để tránh đóng băng cuộn/gõ chữ khi bảng cục bộ có hàng chục nghìn dòng.

### 4.3. CRDT Shallow Snapshot & Collaborative Merge (`Loro` / `Yjs`) (`REQ-MOB-03`)
* Với tài liệu cộng tác chỉnh sửa dài ngày (Rich Text / Tree / Map), dùng **`Loro`** (hỗ trợ Fugue Text CRDT, Moveable Tree và **Shallow Snapshot** giúp cắt ngắn lịch sử vận hành cũ mà không mất khả năng merge offline) hoặc **`Yjs` / `Automerge`**.
* Với bảng dữ liệu nghiệp vụ dạng dòng (như `Evolu`), sử dụng **Hybrid Logical Clock (HLC)** cho từng cột để gộp không mất dữ liệu ở cấp trường mà không bị ảnh hưởng bởi đồng hồ máy sai lệch.

### 4.4. Mobile Performance & Memory Leak Verification (`LeakCanary` & `Flashlight`) (`REQ-MOB-06`)
* **Android Debug Builds:** Thêm `debugImplementation 'com.squareup.leakcanary:leakcanary-android:<version>'` — tự động phát hiện rò rỉ Activity/Fragment/ViewModel ngay trong quá trình dev mà không cần cấu hình phức tạp.
* **Cross-Platform / Android Perf CI:** Dùng **`Flashlight`** (`flashlight measure` / `flashlight test`) đo tự động FPS trung bình, CPU usage, RAM footprint và time-to-interactive trên thiết bị thật để chặn PR gây tụt khung hình.

---

## 5. Mandatory Mobile & Local-First Quality Gates

```bash
# 1. Đo benchmark hiệu năng Mobile (FPS, CPU, RAM) trên thiết bị thật với Flashlight (REQ-MOB-06)
flashlight test --bundleId com.acme.app --testCommand "maestro test flows/checkout.yaml" --resultsFilePath perf.json

# 2. Kiểm tra rò rỉ bộ nhớ & chạy Android Instrumented Tests (bao gồm Multi-Hop Room Migration tests) (REQ-MOB-01, REQ-MOB-06)
./gradlew connectedDebugAndroidTest

# 3. Kiểm tra Web Local-First Drizzle migrations & CRDT merge unit tests (REQ-MOB-01, REQ-MOB-03)
npx drizzle-kit check
npm test -- tests/crdt-merge.spec.ts tests/offline-outbox.spec.ts

# 4. Đối chiếu OWASP MASVS Security Checklist trước khi phát hành Store (REQ-MOB-04)
#    (MASVS-STORAGE, MASVS-CRYPTO, MASVS-AUTH, MASVS-NETWORK, MASVS-PLATFORM)
```
