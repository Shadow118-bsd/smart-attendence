package com.smartattendance.modules.cafe_revenue.internal.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class RevenuePolicyTest {

    @Test
    void calculatesLaborCostPercentAndClassifiesHealthStatus() {
        BigDecimal pctOptimal = RevenuePolicy.calculateLaborCostPercent(
                new BigDecimal("20000000"), new BigDecimal("100000000")
        );
        assertThat(pctOptimal).isEqualByComparingTo("20.0");
        assertThat(RevenuePolicy.classifyLaborCostStatus(pctOptimal)).isEqualTo("OPTIMAL");

        BigDecimal pctWarning = RevenuePolicy.calculateLaborCostPercent(
                new BigDecimal("30000000"), new BigDecimal("100000000")
        );
        assertThat(pctWarning).isEqualByComparingTo("30.0");
        assertThat(RevenuePolicy.classifyLaborCostStatus(pctWarning)).isEqualTo("WARNING");

        BigDecimal pctHigh = RevenuePolicy.calculateLaborCostPercent(
                new BigDecimal("42500000"), new BigDecimal("100000000")
        );
        assertThat(pctHigh).isEqualByComparingTo("42.5");
        assertThat(RevenuePolicy.classifyLaborCostStatus(pctHigh)).isEqualTo("HIGH");

        BigDecimal noRev = RevenuePolicy.calculateLaborCostPercent(new BigDecimal("5000000"), BigDecimal.ZERO);
        assertThat(noRev).isNull();
        assertThat(RevenuePolicy.classifyLaborCostStatus(noRev)).isEqualTo("NO_REVENUE");
    }

    @Test
    void classifiesOverdueUnlockAlertsAt3DaysAnd7Days() {
        LocalDate today = LocalDate.of(2026, 4, 20);

        assertThat(RevenuePolicy.overdueAlertTier("OPEN", today.minusDays(2), today)).isEqualTo("NONE");
        assertThat(RevenuePolicy.overdueAlertTier("OPEN", today.minusDays(3), today)).isEqualTo("ACCOUNTANT_ONLY");
        assertThat(RevenuePolicy.overdueAlertTier("OPEN", today.minusDays(6), today)).isEqualTo("ACCOUNTANT_ONLY");
        assertThat(RevenuePolicy.overdueAlertTier("OPEN", today.minusDays(7), today)).isEqualTo("OWNER_AND_ACCOUNTANT");
        assertThat(RevenuePolicy.overdueAlertTier("OPEN", today.minusDays(10), today)).isEqualTo("OWNER_AND_ACCOUNTANT");
        assertThat(RevenuePolicy.overdueAlertTier("LOCKED", today.minusDays(10), today)).isEqualTo("NONE");
    }

    @Test
    void enforcesRoleMatrixForRevenueManagementAndLockedEditApproval() {
        assertThat(RevenuePolicy.canViewRevenue("ACCOUNTANT")).isTrue();
        assertThat(RevenuePolicy.canViewRevenue("OWNER")).isTrue();
        assertThat(RevenuePolicy.canViewRevenue("MANAGER")).isTrue();
        assertThat(RevenuePolicy.canViewRevenue("ADMIN")).isFalse();
        assertThat(RevenuePolicy.canViewRevenue("EMPLOYEE")).isFalse();

        assertThat(RevenuePolicy.canManageRevenue("ACCOUNTANT")).isTrue();
        assertThat(RevenuePolicy.canManageRevenue("OWNER")).isTrue();
        assertThat(RevenuePolicy.canManageRevenue("ADMIN")).isFalse();
        assertThat(RevenuePolicy.canManageRevenue("MANAGER")).isFalse();
        assertThat(RevenuePolicy.canManageRevenue("EMPLOYEE")).isFalse();

        assertThat(RevenuePolicy.canInputRevenue("ACCOUNTANT")).isTrue();
        assertThat(RevenuePolicy.canInputRevenue("OWNER")).isFalse();
        assertThat(RevenuePolicy.canInputRevenue("ADMIN")).isFalse();
        assertThat(RevenuePolicy.canInputRevenue("MANAGER")).isFalse();

        assertThat(RevenuePolicy.canSubmitOpenRevenue("ACCOUNTANT")).isTrue();
        assertThat(RevenuePolicy.canSubmitOpenRevenue("MANAGER")).isFalse();
        assertThat(RevenuePolicy.canSubmitOpenRevenue("OWNER")).isFalse();
        assertThat(RevenuePolicy.canSubmitOpenRevenue("ADMIN")).isFalse();
        assertThat(RevenuePolicy.canSubmitOpenRevenue("HR")).isFalse();

        assertThat(RevenuePolicy.canViewLaborCost("OWNER")).isTrue();
        assertThat(RevenuePolicy.canViewLaborCost("ADMIN")).isFalse();
        assertThat(RevenuePolicy.canViewLaborCost("ACCOUNTANT")).isFalse();
        assertThat(RevenuePolicy.canViewLaborCost("MANAGER")).isFalse();

        assertThat(RevenuePolicy.canApproveLockedEdit("OWNER")).isTrue();
        assertThat(RevenuePolicy.canApproveLockedEdit("ADMIN")).isFalse();
        assertThat(RevenuePolicy.canApproveLockedEdit("ACCOUNTANT")).isFalse();
        assertThat(RevenuePolicy.canApproveLockedEdit("MANAGER")).isFalse();
    }
}
