package com.smartattendance.shared.security;

import java.security.Principal;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable security principal extracted strictly from a verified JWT (BR-003).
 * Implements java.security.Principal for clean interop with Spring MVC and M3 BiometricPlatformPort.
 */
public record AuthenticatedPrincipal(
        UUID userId,
        UUID tenantId,
        String email,
        String role,
        String employmentType,
        UUID defaultBranchId
) implements Principal {

    private static final Set<String> ORG_ADMIN_ROLES = Set.of("OWNER", "ADMIN");
    private static final Set<String> TENANT_WIDE_ROLES = Set.of("OWNER", "ADMIN", "HR", "ACCOUNTANT");

    @Override
    public String getName() {
        return userId.toString();
    }

    public boolean isOrgAdmin() {
        return role != null && ORG_ADMIN_ROLES.contains(role.toUpperCase());
    }

    public boolean isTenantWide() {
        return role != null && TENANT_WIDE_ROLES.contains(role.toUpperCase());
    }

    public boolean hasAnyRole(String... roles) {
        if (role == null) return false;
        for (String r : roles) {
            if (role.equalsIgnoreCase(r)) return true;
        }
        return false;
    }
}
