package com.smartattendance.integration;

import com.smartattendance.modules.identity_tenant.contracts.BranchSummaryDto;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.modules.identity_tenant.contracts.UserIdentityDto;
import com.smartattendance.modules.payroll.contracts.PayrollAccess;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Composition-root adapter bridging M3 PayrollAccess to M2 Spring Security JWT context
 * and identity_tenant RBAC / ABAC / Device Binding contracts.
 */
class M2PayrollAccessAdapter implements PayrollAccess {

    private static final Set<String> TENANT_WIDE_ROLES = Set.of("OWNER", "ADMIN", "HR", "ACCOUNTANT");

    private final TenantIdentityPort identityPort;

    M2PayrollAccessAdapter(TenantIdentityPort identityPort) {
        this.identityPort = identityPort;
    }

    @Override
    public Actor current(boolean mobile) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof AuthenticatedPrincipal principal)) {
            throw new SecurityException("Unauthenticated payroll access");
        }

        UserIdentityDto user = identityPort.findUserById(principal.tenantId(), principal.userId())
                .filter(UserIdentityDto::active)
                .orElseThrow(() -> new SecurityException("Inactive or unknown user"));

        String role = user.role() != null ? user.role().toUpperCase() : "EMPLOYEE";
        Set<UUID> allowedBranches = resolveBranches(user.tenantId(), role, user.defaultBranchId());

        UUID linkedDevice = null;
        if (mobile) {
            linkedDevice = identityPort.findActiveDeviceId(user.tenantId(), user.id())
                    .map(M2PayrollAccessAdapter::parseUuidOrNull)
                    .orElse(null);
        }

        return new Actor(user.tenantId(), user.id(), role, allowedBranches, linkedDevice);
    }

    private Set<UUID> resolveBranches(UUID tenantId, String role, UUID defaultBranchId) {
        if (TENANT_WIDE_ROLES.contains(role)) {
            return identityPort.findBranchesByTenant(tenantId).stream()
                    .map(BranchSummaryDto::id)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
        if (defaultBranchId != null) {
            return Set.of(defaultBranchId);
        }
        return Set.of();
    }

    private static UUID parseUuidOrNull(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
