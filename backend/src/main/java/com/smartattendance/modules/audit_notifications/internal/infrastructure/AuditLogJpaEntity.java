package com.smartattendance.modules.audit_notifications.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Immutable
@Table(name = "audit_logs")
public class AuditLogJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    @Column(name = "action", nullable = false, length = 80, updatable = false)
    private String action;

    @Column(name = "resource_type", nullable = false, length = 80, updatable = false)
    private String resourceType;

    @Column(name = "resource_id", nullable = false, length = 100, updatable = false)
    private String resourceId;

    @Column(name = "result", nullable = false, length = 20, updatable = false)
    private String result;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "context_json", nullable = false, columnDefinition = "jsonb", updatable = false)
    private Map<String, Object> contextJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AuditLogJpaEntity() {}

    public AuditLogJpaEntity(
            UUID id, UUID tenantId, UUID actorId, String action,
            String resourceType, String resourceId, String result,
            Map<String, Object> contextJson, Instant createdAt
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.actorId = actorId;
        this.action = action;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.result = result;
        this.contextJson = contextJson;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getActorId() { return actorId; }
    public String getAction() { return action; }
    public String getResourceType() { return resourceType; }
    public String getResourceId() { return resourceId; }
    public String getResult() { return result; }
    public Map<String, Object> getContextJson() { return contextJson; }
    public Instant getCreatedAt() { return createdAt; }
}
