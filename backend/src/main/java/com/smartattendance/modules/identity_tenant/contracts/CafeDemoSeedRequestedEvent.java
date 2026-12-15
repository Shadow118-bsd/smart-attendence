package com.smartattendance.modules.identity_tenant.contracts;

import java.util.List;
import java.util.UUID;

/**
 * Domain event emitted when a CAFE organization is onboarded with seedDemoData=true,
 * allowing scheduling to seed standard F&B shift templates without module cycles.
 */
public record CafeDemoSeedRequestedEvent(
        UUID tenantId,
        UUID ownerId,
        UUID primaryBranchId,
        UUID secondaryBranchId,
        List<UUID> seededEmployeeIds
) {}
