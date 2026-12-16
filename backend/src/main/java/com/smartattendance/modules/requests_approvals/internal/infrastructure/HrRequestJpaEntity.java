package com.smartattendance.modules.requests_approvals.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "hr_requests")
class HrRequestJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "request_type", nullable = false, length = 30)
    private String requestType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> payloadJson;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "external_ref_id")
    private UUID externalRefId;

    @Column(name = "dedupe_key", length = 160)
    private String dedupeKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected HrRequestJpaEntity() {}

    HrRequestJpaEntity(
            UUID id, UUID tenantId, UUID userId, String requestType,
            Map<String, Object> payloadJson, String status,
            UUID externalRefId, String dedupeKey, Instant createdAt
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.requestType = requestType;
        this.payloadJson = payloadJson;
        this.status = status;
        this.externalRefId = externalRefId;
        this.dedupeKey = dedupeKey;
        this.createdAt = createdAt;
    }

    UUID getId() { return id; }
    UUID getTenantId() { return tenantId; }
    UUID getUserId() { return userId; }
    String getRequestType() { return requestType; }
    Map<String, Object> getPayloadJson() { return payloadJson; }
    String getStatus() { return status; }
    long getVersion() { return version; }
    UUID getExternalRefId() { return externalRefId; }
    String getDedupeKey() { return dedupeKey; }
    Instant getCreatedAt() { return createdAt; }

    void setStatus(String status) { this.status = status; }
    void setPayloadJson(Map<String, Object> payloadJson) { this.payloadJson = payloadJson; }
}
