package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "branch_wifi_aps")
public class BranchWifiApJpaEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false)
    private UUID branchId;

    @Column(name = "ssid", nullable = false, length = 128)
    private String ssid;

    @Column(name = "bssid", nullable = false, length = 32)
    private String bssid;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected BranchWifiApJpaEntity() {}

    public BranchWifiApJpaEntity(UUID id, UUID tenantId, UUID branchId, String ssid, String bssid, Instant now) {
        this.id = id;
        this.tenantId = tenantId;
        this.branchId = branchId;
        this.ssid = ssid;
        this.bssid = bssid;
        this.active = true;
        this.createdAt = now;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getBranchId() { return branchId; }
    public String getSsid() { return ssid; }
    public String getBssid() { return bssid; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }
}
