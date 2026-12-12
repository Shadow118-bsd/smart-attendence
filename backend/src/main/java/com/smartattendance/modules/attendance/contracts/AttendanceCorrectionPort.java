package com.smartattendance.modules.attendance.contracts;

import java.util.UUID;

/** The approval workflow calls this in its decision transaction. */
public interface AttendanceCorrectionPort {
    void decide(UUID tenant, UUID correction, UUID approver, long expectedVersion, boolean approved);
}
