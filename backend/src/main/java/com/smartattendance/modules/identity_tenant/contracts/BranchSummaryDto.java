package com.smartattendance.modules.identity_tenant.contracts;

import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public record BranchSummaryDto(
        UUID id,
        UUID tenantId,
        String name,
        String address,
        String branchType,
        double latitude,
        double longitude,
        int geofenceRadiusMeters,
        boolean emergencyGpsOnlyMode,
        LocalTime closingTime,
        List<String> approvedBssids,
        Integer maxTempOutCount,
        Integer maxTempOutMinutes
) {}
