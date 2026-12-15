package com.smartattendance.modules.scheduling.contracts;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public contract exposed by scheduling to requests_approvals and M2-M3 integration adapters.
 */
public interface ShiftSchedulePort {

    Optional<WorkShiftContractDto> findShiftById(UUID tenantId, UUID shiftId);

    Optional<AttendanceShiftSnapshotDto> findAssignedShiftForAttendance(UUID tenantId, UUID userId, UUID workShiftId);

    List<RosterPairDto> findEmployeeShiftsInWindow(UUID tenantId, UUID userId, Instant windowStart, Instant windowEnd);

    List<PayrollShiftDto> findEmployeePayrollShifts(UUID tenantId, UUID userId, Instant windowStart, Instant windowEnd);

    List<RosterPairDto> findBranchShiftsInWindow(UUID tenantId, UUID branchId, Instant windowStart, Instant windowEnd);

    boolean isShiftActiveForUser(UUID tenantId, UUID userId, UUID shiftId);

    void reassignShift(UUID tenantId, UUID shiftId, UUID newUserId, long expectedVersion);

    void markSwapStatus(UUID tenantId, UUID swapId, String status);
}
