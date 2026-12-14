package com.smartattendance.modules.requests_approvals.internal.domain;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class HrRequestDecisionPolicyTest {

    @Test
    void validatesRequestTypesAndDecisions() {
        assertThat(HrRequestDecisionPolicy.normalizeUserRequestType("leave")).isEqualTo("LEAVE");
        assertThat(HrRequestDecisionPolicy.normalizeUserRequestType("FACE_REENROLLMENT")).isEqualTo("FACE_REENROLLMENT");
        assertThat(HrRequestDecisionPolicy.normalizeUserRequestType("LATE_CHECKOUT_REVIEW")).isNull();
        assertThat(HrRequestDecisionPolicy.normalizeSystemRequestType("LATE_CHECKOUT_REVIEW")).isEqualTo("LATE_CHECKOUT_REVIEW");

        assertThat(HrRequestDecisionPolicy.normalizeDecision("APPROVE")).isEqualTo("APPROVED");
        assertThat(HrRequestDecisionPolicy.normalizeDecision("reject")).isEqualTo("REJECTED");
        assertThat(HrRequestDecisionPolicy.normalizeDecision("UNKNOWN")).isNull();
    }

    @Test
    void enforcesSelfApprovalAndOptimisticVersionChecks() {
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();

        assertThat(HrRequestDecisionPolicy.isSelfApproval(u1, u1)).isTrue();
        assertThat(HrRequestDecisionPolicy.isSelfApproval(u1, u2)).isFalse();
        assertThat(HrRequestDecisionPolicy.matchesExpectedVersion(2L, 2L)).isTrue();
        assertThat(HrRequestDecisionPolicy.matchesExpectedVersion(2L, 1L)).isFalse();
    }
}
