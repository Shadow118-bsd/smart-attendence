package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "branches")
public class BranchJpaEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "address", columnDefinition = "text")
    private String address;

    @Column(name = "latitude", nullable = false)
    private double latitude;

    @Column(name = "longitude", nullable = false)
    private double longitude;

    @Column(name = "geofence_radius_meters", nullable = false)
    private int geofenceRadiusMeters;

    @Column(name = "emergency_gps_only_mode", nullable = false)
    private boolean emergencyGpsOnlyMode;

    @Column(name = "branch_type", nullable = false, length = 20)
    private String branchType;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BranchJpaEntity() {}

    public BranchJpaEntity(
            UUID id, UUID tenantId, String name, String address,
            double latitude, double longitude, int geofenceRadiusMeters,
            String branchType, Instant now
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.name = name;
        this.address = address;
        this.latitude = latitude;
        this.longitude = longitude;
        this.geofenceRadiusMeters = geofenceRadiusMeters;
        this.emergencyGpsOnlyMode = false;
        this.branchType = branchType;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public String getName() { return name; }
    public String getAddress() { return address; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    public int getGeofenceRadiusMeters() { return geofenceRadiusMeters; }
    public boolean isEmergencyGpsOnlyMode() { return emergencyGpsOnlyMode; }
    public String getBranchType() { return branchType; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void updateLocation(double latitude, double longitude, int geofenceRadiusMeters, Instant now) {
        this.latitude = latitude;
        this.longitude = longitude;
        if (geofenceRadiusMeters > 0) this.geofenceRadiusMeters = geofenceRadiusMeters;
        this.updatedAt = now;
    }
}
