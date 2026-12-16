package com.smartattendance.modules.identity_tenant.internal.domain;

import com.smartattendance.modules.identity_tenant.internal.domain.IdentityModels.BranchInvite;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BranchInvitePolicyTest {

    @Test
    void computesStrictOneHourExpiryAndEvaluatesStatus() {
        Instant created = Instant.parse("2026-04-15T08:00:00Z");
        Instant expires = BranchInvitePolicy.computeExpiry(created);
        assertThat(expires).isEqualTo(created.plus(60, ChronoUnit.MINUTES));

        BranchInvite active = new BranchInvite(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "CF-7K9P2X",
                UUID.randomUUID(), true, expires, null, "ACTIVE", created
        );

        assertThat(BranchInvitePolicy.isUsable(active, created.plus(59, ChronoUnit.MINUTES))).isTrue();
        assertThat(BranchInvitePolicy.effectiveStatus(active, created.plus(59, ChronoUnit.MINUTES))).isEqualTo("ACTIVE");

        assertThat(BranchInvitePolicy.isUsable(active, expires)).isFalse();
        assertThat(BranchInvitePolicy.effectiveStatus(active, expires)).isEqualTo("EXPIRED");

        BranchInvite revoked = new BranchInvite(
                active.id(), active.tenantId(), active.branchId(), active.code(),
                active.createdBy(), true, expires, created.plus(10, ChronoUnit.MINUTES), "REVOKED", created
        );
        assertThat(BranchInvitePolicy.isUsable(revoked, created.plus(15, ChronoUnit.MINUTES))).isFalse();
        assertThat(BranchInvitePolicy.effectiveStatus(revoked, created.plus(15, ChronoUnit.MINUTES))).isEqualTo("REVOKED");
    }

    @Test
    void enforcesBranchInvitePermissionsAndDisplayFormatting() {
        UUID b1 = UUID.randomUUID();
        UUID b2 = UUID.randomUUID();

        assertThat(BranchInvitePolicy.canManageBranchInvites("OWNER", null, b1)).isTrue();
        assertThat(BranchInvitePolicy.canManageBranchInvites("ADMIN", b2, b1)).isTrue();
        assertThat(BranchInvitePolicy.canManageBranchInvites("HR", b2, b1)).isTrue();
        assertThat(BranchInvitePolicy.canManageBranchInvites("MANAGER", b1, b1)).isTrue();
        assertThat(BranchInvitePolicy.canManageBranchInvites("MANAGER", b1, b2)).isFalse();
        assertThat(BranchInvitePolicy.canManageBranchInvites("ACCOUNTANT", b1, b1)).isFalse();
        assertThat(BranchInvitePolicy.canManageBranchInvites("EMPLOYEE", b1, b1)).isFalse();

        assertThat(BranchInvitePolicy.formatDisplayNameWithTitle("Lê Minh Khôi", "Barista", "EMPLOYEE"))
                .isEqualTo("Lê Minh Khôi - Barista");
        assertThat(BranchInvitePolicy.formatDisplayNameWithTitle("Nguyễn Lan", null, "ACCOUNTANT"))
                .isEqualTo("Nguyễn Lan - Kế toán");

        String code = BranchInvitePolicy.generateInviteCode();
        assertThat(code).startsWith("CF-").hasSize(9);
    }
}
