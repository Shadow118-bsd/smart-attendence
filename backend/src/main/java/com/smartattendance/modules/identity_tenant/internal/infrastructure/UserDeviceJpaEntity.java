package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_devices")
public class UserDeviceJpaEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "device_id", nullable = false, length = 128)
    private String deviceId;

    @Column(name = "device_name", length = 150)
    private String deviceName;

    @Column(name = "public_key_spki", columnDefinition = "text")
    private String publicKeySpki;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "bound_at", nullable = false)
    private Instant boundAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    protected UserDeviceJpaEntity() {}

    public UserDeviceJpaEntity(
            UUID id, UUID tenantId, UUID userId, String deviceId,
            String deviceName, String publicKeySpki, Instant now
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.deviceId = deviceId;
        this.deviceName = deviceName;
        this.publicKeySpki = publicKeySpki;
        this.status = "ACTIVE";
        this.boundAt = now;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getUserId() { return userId; }
    public String getDeviceId() { return deviceId; }
    public String getDeviceName() { return deviceName; }
    public String getPublicKeySpki() { return publicKeySpki; }
    public String getStatus() { return status; }
    public Instant getBoundAt() { return boundAt; }
    public Instant getRevokedAt() { return revokedAt; }

    public void setPublicKeySpki(String publicKeySpki) {
        this.publicKeySpki = publicKeySpki;
    }

    public void revoke(Instant now) {
        this.status = "REVOKED";
        this.revokedAt = now;
    }
}
