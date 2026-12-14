# ADR-001: Pure Java 17 HS256 JWT, Composition-Root M2–M3 Integration & Additive Flyway V7

- **Status:** Accepted
- **Date:** 2026-12-13
- **Owner:** Member 2 (Core Platform, Identity/Tenant, Scheduling, Requests/Approvals, Audit/Notifications & Web Admin)
- **Applicable Rules:** `REQ-ARC-02`, `REQ-SEC-01`, `REQ-ATZ-01`, `REQ-CFG-03`, `REQ-DOM-05`, `BR-001`..`BR-007`

## 1. Context
Module 2 owns the Core Platform (`shared/security`, `shared/error`, `shared/web`, `shared/time`), four domain modules (`identity_tenant`, `scheduling`, `requests_approvals`, `audit_notifications`), and the Web Admin UI. Three architectural constraints shaped this implementation on branch `Develop`:
1. **Zero Unauthorized External Dependencies:** `backend/pom.xml` intentionally does not declare third-party JWT libraries (`jjwt`/`nimbus`), while Android (`SecureSessionManager.java`) requires RFC 7519 HS256 JWT payloads carrying `sub` and `tenantId` UUID claims plus device EC P-256 public key pinning (`SignedFace.publicKey`).
2. **Acyclic Modular Monolith Boundaries with Module 3:** Module 3 (`biometrics` & `attendance`) exposes inbound ports (`BiometricPlatformPort`, `AttendanceContextPort`, `AttendanceCorrectionWorkflow`) and outbound ports (`BiometricReenrollmentPort`, `AttendanceCorrectionPort`, `AttendanceQueryPort`), while `ModuleBoundaryArchitectureTest` strictly enforces `slices().matching("..modules.(*)..").should().beFreeOfCycles()` and private `internal/` packages. Furthermore, `M3PostgresTest` supplies its own `@TestConfiguration` `Platform` bean implementing all three inbound ports.
3. **Backward-Compatible Schema Evolution:** Flyway migrations `V1`–`V6` are already owned by the base schema and Module 3 (`biometrics`/`attendance`). Module 2 requires additive columns and tables for device EC P-256 SPKI keys, branch-scoped shift policy attributes, shift swaps, deduplicated notifications/system requests, and evidence ownership tracking without mutating `V1`–`V6`.

## 2. Decision
1. **Pure Java 17 HS256 JWT & Opaque Refresh Rotation:** Implement `JwtTokenProvider` using `javax.crypto.Mac` (`HmacSHA256`), constant-time `MessageDigest.isEqual`, fail-fast `@PostConstruct` 256-bit secret validation (`REQ-CFG-03`), CSPRNG opaque refresh tokens stored as SHA-256 hashes, rotation with reuse detection (revoking all active sessions on reuse), and `JwtAuthenticationFilter` registered strictly inside `SecurityConfig`'s `SecurityFilterChain` (never as a standalone `@Component` servlet filter).
2. **Strict Inward DIP Across All 4 M2 Modules:** Each M2 module isolates `contracts/`, `internal/domain/` (pure Java 17, 0% Spring/JPA), `internal/application/port/` (outbound store ports), `internal/application/`, `internal/infrastructure/` (top-level package-private Spring Data JPA repositories + adapters), and `internal/presentation/`. All new UUIDs use `TimeOrderedUuid.create(Instant)` (UUIDv7) with injected `Clock`.
3. **Composition-Root Adapters + `DeferredImportSelector` (`com.smartattendance.integration`):** Place `M2BiometricPlatformAdapter`, `M2AttendanceContextAdapter`, `M2AttendanceCorrectionWorkflowAdapter`, and `ManagerLivePresenceController` outside `modules.*` in `com.smartattendance.integration`, importing ONLY `modules.*.contracts.*` and `shared.*`. Register the three inbound port adapters via `M2PlatformIntegrationConfiguration`'s `DeferredImportSelector` with `@ConditionalOnMissingBean(...)` so `@TestConfiguration` test doubles (e.g. `M3PostgresTest`) override them cleanly without bean collision while production and end-to-end tests wire M2↔M3 automatically.
4. **Scoped Error Handling & Additive Flyway `V7`:** Scope `GlobalExceptionHandler` via `basePackages` to M2 modules and `com.smartattendance.integration` so M3's `BiometricErrors`/`AttendanceErrors` handlers remain untouched. Ship all M2 schema additions exclusively in `V7__module2_platform_schema.sql`.

## 3. Alternatives Considered
- **Adding `jjwt` or `spring-boot-starter-oauth2-resource-server` to `pom.xml`:** Rejected to avoid introducing unapproved external libraries and to keep JWT claims 100% aligned with the existing Android `SecureSessionManager` parser.
- **Implementing `BiometricPlatformPort`/`AttendanceContextPort` directly inside `identity_tenant` or `requests_approvals`:** Rejected because `requests_approvals` calls `BiometricReenrollmentPort` and `AttendanceCorrectionPort`; implementing M3's inbound ports inside M2 modules would introduce a module cycle violating `ModuleBoundaryArchitectureTest`.
- **Registering M2↔M3 adapters with a regular `@Configuration` + `@ConditionalOnMissingBean`:** Rejected because `@ComponentScan` processes component-scanned `@Configuration` classes before inner `@TestConfiguration` classes, which would cause `NoUniqueBeanDefinitionException` in `M3PostgresTest`.

## 4. Consequences
- **Positive:** Zero new Maven/npm/Gradle dependencies; 0 module dependency cycles; 100% compatibility with `dev-stub` profile, `M3PostgresTest` (all 22 PostgreSQL tests), and full live M2+M3 integration; strict Inward DIP verified mechanically by ArchUnit.
- **Trade-offs:** HS256 uses a symmetric secret (suitable for a Modular Monolith); migrating to asymmetric RS256/EdDSA for external microservices in the future will require updating `JwtTokenProvider` and distributing a public JWKS endpoint.

## 5. Verification Criteria
- `ModuleBoundaryArchitectureTest` passes all M3 and M2 boundary, Inward DIP, and acyclicity assertions.
- Unit tests cover `JwtTokenProvider`, `AuditRecord` redaction, `IdentityAccessPolicy` (including EC P-256 SPKI parsing), `ShiftOverlapPolicy` (overlap, split shifts, Clopening Guard, midnight fixed breaks), and `HrRequestDecisionPolicy`.
- Real PostgreSQL 16 test run (`mvn verify` with `M3_TEST_POSTGRES_URL`) executes all 22 `M3PostgresTest` cases AND full end-to-end `Module2AndM3IntegrationTest` (including real signed ECDSA P-256 face enrollment + attendance check-in + live presence + HR approval optimistic locking + immutable 6-field audit trail) with 0 failures and 0 skipped tests.
- `web-admin` passes `npm run typecheck` and `npm run build` with 0 errors; `mobile` passes `testDebugUnitTest`, `lintDebug`, and `assembleDebug`.

## 6. Rollback / Reversibility Plan
- **Application layer:** Removing `com.smartattendance.integration` or toggling `@Profile("dev-stub")` cleanly reverts to standalone stub mode without affecting M1 or M3 code.
- **Database layer:** `V7__module2_platform_schema.sql` is purely additive (`ADD COLUMN IF NOT EXISTS`, `CREATE TABLE IF NOT EXISTS`, expanded `CHECK` constraint). If needed, a follow-up `V8` migration can drop the new tables/columns without data loss to `V1`–`V6` tables.
