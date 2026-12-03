# TECHNOLOGY PROFILE: JAVA 21 + SPRING BOOT 3 BACKEND

> **Status:** Active Technology Binding (Enterprise Java Reference Stack)  
> **Target Ecosystem:** Java 21 LTS · Spring Boot 3 · Spring Modulith · Spring Data JPA · PostgreSQL 16 · Resilience4j · ArchUnit  
> **Base Constitution:** [00-CORE_PRINCIPLES.md](../00-CORE_PRINCIPLES.md) + [backend-architecture.md](../domains/backend-architecture.md) + [security-and-auth.md](../domains/security-and-auth.md)  
> **Version:** 3.0.0

---

## 1. Stack Overview & Layer Mapping

| Architectural Concern (`CORE / DOMAINS`) | Technology Choice | Package / Tool |
| :--- | :--- | :--- |
| **Presentation / HTTP & Validation** | Spring Web MVC + Bean Validation (Jakarta) | `spring-boot-starter-web`, `spring-boot-starter-validation` |
| **Modular Monolith & Event Registry** | Spring Modulith (Public API vs `internal/`) | `spring-modulith-starter-core`, `spring-modulith-events-jpa` |
| **Application & Domain Logic** | Pure Java 21 (Records, Sealed Types, `BigDecimal`) | Không import `jakarta.persistence` / `org.springframework.web` trong `domain` |
| **Persistence, Migration & Locking** | Spring Data JPA / JDBC + Flyway + PostgreSQL 16 | `spring-boot-starter-data-jpa`, `flyway-core`, `HikariCP` |
| **Idempotency & Distributed Job Lock** | Idempotence4j (Primary DB) + ShedLock | `com.transferwise.idempotence4j`, `net.javacrumbs.shedlock` |
| **AuthN, Session & AuthZ** | Spring Security + Spring Session / Keycloak + Casbin | `spring-boot-starter-security`, `spring-session-data-redis`, `keycloak`, `jcasbin` |
| **External Resilience *(Conditional)*** | Resilience4j (Timeout, Retry, Circuit Breaker, Bulkhead) | `resilience4j-spring-boot3` |
| **Rule Engine & FSM *(Conditional)*** | EvalEx (Safe AST) / Apache KIE DMN + Spring State Machine | `com.ezylang:EvalEx`, `kie-dmn`, `spring-statemachine` |
| **Distributed Saga & Event Sourcing *(Conditional)*** | Eventuate Tram Sagas / Axon Framework — xem [event-sourcing-stack.md](./event-sourcing-stack.md) | `eventuate-tram-sagas`, `axon-spring-boot-starter` |
| **Testing & Architecture Verification** | JUnit 5 + Testcontainers + ArchUnit + Spring Modulith Test | `junit-jupiter`, `testcontainers`, `archunit-junit5`, `spring-modulith-starter-test` |

---

## 2. Golden Path by Complexity Level (Đồng Bộ `00-CORE §0.4`)

| Thành phần | Level 1: Low | Level 2: Moderate | Level 3: High | Level 4: Very High |
| :--- | :--- | :--- | :--- | :--- |
| **Kiến trúc Mã nguồn** | Spring MVC phẳng (Service → JPA Repo) | 4 tầng Clean Layers theo feature | **Spring Modulith** khóa `internal/` + `ArchUnit` | Modular Monolith / Microservices (Spring Boot) |
| **Rule Engine *(Conditional)*** | Hardcode Domain | `EvalEx` (AST + `BigDecimal`, cache biểu thức) | Decision Table (`KIE DMN`) + Static Lint + Trace | Versioned Rule Service |
| **Persistence & Transaction** | PostgreSQL + JPA + Flyway | + `@Transactional` tại Application Service | + HikariCP Pool Tuning + Read Replica + Cursor Query | Polyglot / Event Sourcing (`Axon`) |
| **Concurrency & Async** | Single-query / `UNIQUE` DB | Atomic `@Modifying` SQL (`WHERE stock >= :qty`) | `@Version` (Optimistic) + `idempotence4j` + `ShedLock` | Transactional Outbox + Kafka + `Eventuate Tram Sagas` |
| **Security & Observability** | Spring Security Session/JWT + Bean Validation | + Method Security (`@PreAuthorize`) + Audit Log | + Keycloak OIDC + ABAC/Casbin + Immutable Audit + OTel | + Zero-Trust + Secret Manager + HSM |
| **Testing *(Risk-Based)*** | JUnit 5 Unit Test lõi | + `@SpringBootTest` + Testcontainers PostgreSQL | + `ArchUnit` + `ApplicationModules.verify()` + Toxiproxy | + Pact Contract Test + Chaos Testing |

---

## 3. Concrete Package Layout & Modulith Conventions (Java)

Ánh xạ vật lý cho Conceptual Layout tại [backend-architecture.md §4.1](../domains/backend-architecture.md#41-cấu-trúc-khái-niệm-chuẩn-conceptual-reference-layout-package-by-feature):

```text
src/main/java/com/<org>/<app>/
├── <feature>/                            # vd: order, inventory, identity (Spring Modulith Module)
│   ├── OrderApi.java                     # 🌐 PUBLIC API (root package hoặc @NamedInterface("contracts"))
│   ├── OrderDto.java                     # Java Record (Contract DTO bất biến)
│   ├── OrderCreatedEvent.java            # Public Domain/Integration Event
│   └── internal/                         # 🔒 PRIVATE (Spring Modulith + ArchUnit CHẶN import từ ngoài!)
│       ├── presentation/                 # @RestController, Request/Response Records
│       ├── application/                  # UseCase (@Service + @Transactional), Outward Ports
│       ├── domain/                       # Pure Java Entities, Value Objects (BigDecimal), Transition Maps
│       └── infrastructure/               # JPA Entities, SpringDataRepo, Adapters, Mappers
├── shared/
│   ├── kernel/                           # Money, EntityId (Value Objects bất biến)
│   └── error/                            # ProblemDetail (RFC 7807) @RestControllerAdvice
└── Application.java                      # 🚀 COMPOSITION ROOT (Spring Boot Entrypoint)
```

* **Quy ước bắt buộc:** Dùng **Java `record`** cho DTO và Command (bất biến, chống Mass Assignment — **cấm** bind trực tiếp `@RequestBody` vào `@Entity` JPA!); mọi class nội bộ đặt trong `internal/` để Spring Modulith & ArchUnit tự động chặn rò rỉ.

---

## 4. Critical Production Patterns & Reference Snippets

### 4.1. Anti-Mass Assignment (Java Record DTO) & RFC 7807 `ProblemDetail`
```java
// ✅ Java Record Input DTO chỉ khai báo tường minh trường cho phép sửa (REQ-VAL-06)
public record CreateOrderRequest(
    @NotNull UUID customerId,
    @NotEmpty @Size(max = 50) List<@Valid OrderItemRequest> items
) {}

// ✅ Global Error Handler chuẩn RFC 7807 tích hợp sẵn của Spring 6+ (REQ-ERR-03)
@RestControllerAdvice
class GlobalExceptionHandler {
    @ExceptionHandler(DomainConflictException.class)
    ProblemDetail handleConflict(DomainConflictException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        pd.setProperty("code", ex.getErrorCode()); // Không lộ stack trace
        return pd;
    }
}
```

### 4.2. Atomic Conditional Update, `idempotence4j` & `ShedLock`
```java
// ✅ Atomic Conditional Update chống bán âm kho (REQ-DB-02)
@Modifying
@Query("UPDATE ProductEntity p SET p.stock = p.stock - :qty WHERE p.id = :id AND p.stock >= :qty")
int decrementStockAtomic(@Param("id") UUID id, @Param("qty") int qty);

// ✅ Distributed Lock cho Cron đa replica có trần lockAtMostFor + assertLocked (REQ-DB-04)
@Scheduled(cron = "0 */5 * * * *")
@SchedulerLock(name = "outboxRelayJob", lockAtMostFor = "4m", lockAtLeastFor = "30s")
public void relayOutboxEvents() {
    LockAssert.assertLocked(); // Chặn lỗi cấu hình ngầm
    outboxRelayService.publishPendingBatch();
}
```

### 4.3. Resilience4j Ordering & Graceful Shutdown (`application.yml`)
```yaml
# ✅ Graceful Shutdown 4 bước tích hợp sẵn Spring Boot (REQ-FLO-03)
server:
  shutdown: graceful
spring:
  lifecycle:
    timeout-per-shutdown-phase: 20s
management:
  endpoint.health.probes.enabled: true # Tự trả 503 Readiness khi nhận SIGTERM
```
* **Thứ tự Resilience4j (`REQ-EXT-01`):** `Fallback (ngoài cùng) → Retry (chỉ lỗi tạm thời + Idempotent) → CircuitBreaker → TimeLimiter → Bulkhead (trong cùng)`.

---

## 5. Automated Architecture, Contract & Security Enforcement (CI/CD)

| Quy chuẩn cần ép (`REQ-*`) | Công cụ Chuẩn (Java/Spring) | Lệnh / Bài Test trên CI |
| :--- | :--- | :--- |
| **Inward DIP & Module `internal/` (`REQ-DEP-01..05`, `REQ-MOD-02`)** | `ArchUnit` + `Spring Modulith` | `ApplicationModules.of(Application.class).verify()` + `ArchTest` (hỗ trợ `FreezingArchRule` Ratchet!) |
| **API Contract Lint & Breaking Change (`REQ-API-02`)** | `springdoc-openapi` + `spectral` + `oasdiff` | `oasdiff breaking main.yaml pr.yaml --fail-on ERR` |
| **Real DB Integration & Fault Injection (`REQ-TST-01..02`)** | `JUnit 5` + `Testcontainers` + `Toxiproxy` | `./mvnw verify` |
| **SCA & Secret Scanning (`REQ-SEC-04`, `REQ-CFG-01`)** | `OWASP Dependency-Check` / `Trivy` + `gitleaks` | Chặn merge khi có CVE High/Critical hoặc lộ secret |
