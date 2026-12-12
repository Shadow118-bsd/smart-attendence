package com.smartattendance.modules.biometrics.contracts;

import java.util.UUID;

/** The approvals module calls this only after approving a reenrollment request. */
public interface BiometricReenrollmentPort {
    void approve(UUID tenantId, UUID userId, UUID approverId, UUID approvalId);
}
