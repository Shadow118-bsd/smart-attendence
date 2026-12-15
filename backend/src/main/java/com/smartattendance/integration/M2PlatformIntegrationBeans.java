package com.smartattendance.integration;

import com.smartattendance.modules.attendance.contracts.AttendanceContextPort;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionWorkflow;
import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.modules.payroll.contracts.PayrollAccess;
import com.smartattendance.modules.payroll.contracts.PayrollContextPort;
import com.smartattendance.modules.payroll.contracts.PayrollQueryPort;
import com.smartattendance.modules.requests_approvals.contracts.RequestApprovalPort;
import com.smartattendance.modules.scheduling.contracts.ShiftSchedulePort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Intentionally unannotated with @Configuration/@Component so component scanning does not
 * evaluate it early; imported strictly via M2PlatformIntegrationConfiguration.DeferredSelector.
 */
class M2PlatformIntegrationBeans {

    @Bean
    @ConditionalOnMissingBean(BiometricPlatformPort.class)
    BiometricPlatformPort m2BiometricPlatformPort(
            TenantIdentityPort identityPort,
            AuditNotificationPort auditNotification
    ) {
        return new M2BiometricPlatformAdapter(identityPort, auditNotification);
    }

    @Bean
    @ConditionalOnMissingBean(AttendanceContextPort.class)
    AttendanceContextPort m2AttendanceContextPort(
            TenantIdentityPort identityPort,
            ShiftSchedulePort shiftSchedulePort,
            RequestApprovalPort requestApprovalPort,
            AuditNotificationPort auditNotification,
            ObjectProvider<PayrollQueryPort> payrollQueryProvider
    ) {
        return new M2AttendanceContextAdapter(
                identityPort, shiftSchedulePort, requestApprovalPort, auditNotification, payrollQueryProvider
        );
    }

    @Bean
    @ConditionalOnMissingBean(AttendanceCorrectionWorkflow.class)
    AttendanceCorrectionWorkflow m2AttendanceCorrectionWorkflow(
            TenantIdentityPort identityPort,
            RequestApprovalPort requestApprovalPort,
            AuditNotificationPort auditNotification,
            ObjectProvider<PayrollQueryPort> payrollQueryProvider
    ) {
        return new M2AttendanceCorrectionWorkflowAdapter(
                identityPort, requestApprovalPort, auditNotification, payrollQueryProvider
        );
    }

    @Bean
    @ConditionalOnMissingBean(PayrollAccess.class)
    PayrollAccess m2PayrollAccess(TenantIdentityPort identityPort) {
        return new M2PayrollAccessAdapter(identityPort);
    }

    @Bean
    @ConditionalOnMissingBean(PayrollContextPort.class)
    PayrollContextPort m2PayrollContextPort(
            TenantIdentityPort identityPort,
            ShiftSchedulePort shiftSchedulePort,
            RequestApprovalPort requestApprovalPort,
            AuditNotificationPort auditNotification
    ) {
        return new M2PayrollContextAdapter(
                identityPort, shiftSchedulePort, requestApprovalPort, auditNotification
        );
    }
}
