package com.smartattendance.modules.scheduling.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "shift_templates")
class ShiftTemplateJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "branch_id")
    private UUID branchId;

    @Column(name = "branch_type", length = 20)
    private String branchType;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "shift_pattern", nullable = false, length = 30)
    private String shiftPattern;

    @Column(name = "min_rest_minutes_between_shifts", nullable = false)
    private int minRestMinutesBetweenShifts;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "crosses_midnight", nullable = false)
    private boolean crossesMidnight;

    @Column(name = "break_policy", nullable = false, length = 30)
    private String breakPolicy;

    @Column(name = "break_start_time")
    private LocalTime breakStartTime;

    @Column(name = "break_end_time")
    private LocalTime breakEndTime;

    @Column(name = "max_break_minutes")
    private Integer maxBreakMinutes;

    @Column(name = "heartbeat_enabled", nullable = false)
    private boolean heartbeatEnabled;

    @Column(name = "heartbeat_interval_minutes", nullable = false)
    private int heartbeatIntervalMinutes;

    @Column(name = "late_grace_minutes")
    private Integer lateGraceMinutes;

    @Column(name = "early_leave_grace_minutes")
    private Integer earlyLeaveGraceMinutes;

    @Column(name = "max_temp_out_minutes")
    private Integer maxTempOutMinutes;

    @Column(name = "required_work_minutes")
    private Integer requiredWorkMinutes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ShiftTemplateJpaEntity() {}

    ShiftTemplateJpaEntity(
            UUID id, UUID tenantId, UUID branchId, String branchType, String name,
            String shiftPattern, int minRestMinutesBetweenShifts,
            LocalTime startTime, LocalTime endTime, boolean crossesMidnight,
            String breakPolicy, LocalTime breakStartTime, LocalTime breakEndTime,
            Integer maxBreakMinutes, boolean heartbeatEnabled, int heartbeatIntervalMinutes,
            Integer lateGraceMinutes, Integer earlyLeaveGraceMinutes,
            Integer maxTempOutMinutes, Integer requiredWorkMinutes, Instant createdAt
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.branchId = branchId;
        this.branchType = branchType;
        this.name = name;
        this.shiftPattern = shiftPattern;
        this.minRestMinutesBetweenShifts = minRestMinutesBetweenShifts;
        this.startTime = startTime;
        this.endTime = endTime;
        this.crossesMidnight = crossesMidnight;
        this.breakPolicy = breakPolicy;
        this.breakStartTime = breakStartTime;
        this.breakEndTime = breakEndTime;
        this.maxBreakMinutes = maxBreakMinutes;
        this.heartbeatEnabled = heartbeatEnabled;
        this.heartbeatIntervalMinutes = heartbeatIntervalMinutes;
        this.lateGraceMinutes = lateGraceMinutes;
        this.earlyLeaveGraceMinutes = earlyLeaveGraceMinutes;
        this.maxTempOutMinutes = maxTempOutMinutes;
        this.requiredWorkMinutes = requiredWorkMinutes;
        this.createdAt = createdAt;
    }

    UUID getId() { return id; }
    UUID getTenantId() { return tenantId; }
    UUID getBranchId() { return branchId; }
    String getBranchType() { return branchType; }
    String getName() { return name; }
    String getShiftPattern() { return shiftPattern; }
    int getMinRestMinutesBetweenShifts() { return minRestMinutesBetweenShifts; }
    LocalTime getStartTime() { return startTime; }
    LocalTime getEndTime() { return endTime; }
    boolean isCrossesMidnight() { return crossesMidnight; }
    String getBreakPolicy() { return breakPolicy; }
    LocalTime getBreakStartTime() { return breakStartTime; }
    LocalTime getBreakEndTime() { return breakEndTime; }
    Integer getMaxBreakMinutes() { return maxBreakMinutes; }
    boolean isHeartbeatEnabled() { return heartbeatEnabled; }
    int getHeartbeatIntervalMinutes() { return heartbeatIntervalMinutes; }
    Integer getLateGraceMinutes() { return lateGraceMinutes; }
    Integer getEarlyLeaveGraceMinutes() { return earlyLeaveGraceMinutes; }
    Integer getMaxTempOutMinutes() { return maxTempOutMinutes; }
    Integer getRequiredWorkMinutes() { return requiredWorkMinutes; }
    Instant getCreatedAt() { return createdAt; }
}
