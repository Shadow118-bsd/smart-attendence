package com.smartattendance.modules.identity_tenant.contracts;

import java.util.UUID;

public record UserIdentityDto(
        UUID id,
        UUID tenantId,
        String employeeCode,
        String fullName,
        String email,
        String role,
        String employmentType,
        UUID defaultBranchId,
        boolean active
) {}
