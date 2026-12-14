package com.smartattendance.modules.identity_tenant.contracts;

import java.util.List;
import java.util.UUID;

public record BranchSummaryDto(
        UUID id,
        UUID tenantId,
        String name,
        String branchType,
        double latitude,
        double longitude,
        int geofenceRadiusMeters,
        boolean emergencyGpsOnlyMode,
        List<String> approvedBssids
) {}
