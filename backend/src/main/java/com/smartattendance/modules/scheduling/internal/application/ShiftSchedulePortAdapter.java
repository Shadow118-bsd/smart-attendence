package com.smartattendance.modules.scheduling.internal.application;

import com.smartattendance.modules.scheduling.contracts.AttendanceShiftSnapshotDto;
import com.smartattendance.modules.scheduling.contracts.PayrollShiftDto;
import com.smartattendance.modules.scheduling.contracts.RosterPairDto;
import com.smartattendance.modules.scheduling.contracts.ShiftSchedulePort;
import com.smartattendance.modules.scheduling.contracts.WorkShiftContractDto;
import com.smartattendance.modules.scheduling.internal.application.port.SchedulingStorePort;
import com.smartattendance.modules.scheduling.internal.domain.SchedulingModels.ShiftTemplate;
import com.smartattendance.modules.scheduling.internal.domain.SchedulingModels.WorkShift;
import com.smartattendance.modules.scheduling.internal.domain.ShiftOverlapPolicy;
import com.smartattendance.shared.error.AppException;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@Profile("!dev-stub")
public class ShiftSchedulePortAdapter implements ShiftSchedulePort {

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final SchedulingStorePort store;

    public ShiftSchedulePortAdapter(SchedulingStorePort store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WorkShiftContractDto> findShiftById(UUID tenantId, UUID shiftId) {
        return store.findWorkShiftById(tenantId, shiftId).map(s -> {
            ShiftTemplate tpl = s.shiftTemplateId() == null ? null
                    : store.findTemplateById(tenantId, s.shiftTemplateId()).orElse(null);
            return new WorkShiftContractDto(
                    s.id(), s.tenantId(), s.branchId(), s.userId(),
                    tpl != null ? tpl.name() : "Ca làm việc",
                    s.scheduledStartAt(), s.scheduledEndAt(),
                    tpl != null && tpl.crossesMidnight(),
                    tpl != null ? tpl.breakPolicy() : "NONE",
                    tpl == null || tpl.heartbeatEnabled(),
                    s.status(), s.version()
            );
        });
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AttendanceShiftSnapshotDto> findAssignedShiftForAttendance(
            UUID tenantId, UUID userId, UUID workShiftId
    ) {
        return store.findWorkShiftById(tenantId, workShiftId)
                .filter(s -> s.userId().equals(userId))
                .map(s -> {
                    ShiftTemplate tpl = s.shiftTemplateId() == null ? null
                            : store.findTemplateById(tenantId, s.shiftTemplateId()).orElse(null);
                    String breakPolicy = tpl != null ? tpl.breakPolicy() : "NONE";
                    ShiftOverlapPolicy.FixedBreakWindow fixedBreak =
                            (tpl != null && "FIXED_WINDOW".equals(breakPolicy))
                                    ? ShiftOverlapPolicy.resolveFixedBreak(
                                            s.scheduledStartAt(), s.scheduledEndAt(),
                                            tpl.breakStartTime(), tpl.breakEndTime(), DEFAULT_ZONE
                                    )
                                    : null;
                    return new AttendanceShiftSnapshotDto(
                            s.id(),
                            s.branchId(),
                            s.scheduledStartAt(),
                            s.scheduledEndAt(),
                            breakPolicy,
                            fixedBreak != null ? fixedBreak.startsAt() : null,
                            fixedBreak != null ? fixedBreak.endsAt() : null,
                            tpl == null || tpl.heartbeatEnabled(),
                            "CANCELLED".equalsIgnoreCase(s.status()),
                            tpl != null && tpl.heartbeatIntervalMinutes() > 0 ? tpl.heartbeatIntervalMinutes() : 3,
                            tpl != null ? tpl.lateGraceMinutes() : null,
                            tpl != null ? tpl.earlyLeaveGraceMinutes() : null,
                            tpl != null ? tpl.maxBreakMinutes() : null,
                            tpl != null ? tpl.maxTempOutMinutes() : null,
                            tpl != null ? tpl.requiredWorkMinutes() : null
                    );
                });
    }

    @Override
    @Transactional(readOnly = true)
    public List<RosterPairDto> findEmployeeShiftsInWindow(
            UUID tenantId, UUID userId, Instant windowStart, Instant windowEnd
    ) {
        return store.findUserShiftsInRange(tenantId, userId, windowStart, windowEnd).stream()
                .map(s -> new RosterPairDto(
                        s.userId(), s.id(), s.branchId(), s.scheduledStartAt(), s.scheduledEndAt(),
                        "CANCELLED".equalsIgnoreCase(s.status())
                ))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PayrollShiftDto> findEmployeePayrollShifts(
            UUID tenantId, UUID userId, Instant windowStart, Instant windowEnd
    ) {
        return store.findUserShiftsInRange(tenantId, userId, windowStart, windowEnd).stream()
                .map(s -> {
                    ShiftTemplate tpl = s.shiftTemplateId() == null ? null
                            : store.findTemplateById(tenantId, s.shiftTemplateId()).orElse(null);
                    String breakPolicy = tpl != null ? tpl.breakPolicy() : "NONE";
                    ShiftOverlapPolicy.FixedBreakWindow fixedBreak =
                            (tpl != null && "FIXED_WINDOW".equals(breakPolicy))
                                    ? ShiftOverlapPolicy.resolveFixedBreak(
                                            s.scheduledStartAt(), s.scheduledEndAt(),
                                            tpl.breakStartTime(), tpl.breakEndTime(), DEFAULT_ZONE
                                    )
                                    : null;
                    return new PayrollShiftDto(
                            s.id(),
                            s.branchId(),
                            s.scheduledStartAt(),
                            s.scheduledEndAt(),
                            tpl != null ? tpl.shiftPattern() : "FIXED",
                            breakPolicy,
                            fixedBreak != null ? fixedBreak.startsAt() : null,
                            fixedBreak != null ? fixedBreak.endsAt() : null,
                            tpl != null ? tpl.requiredWorkMinutes() : null,
                            "CANCELLED".equalsIgnoreCase(s.status()),
                            s.version()
                    );
                })
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RosterPairDto> findBranchShiftsInWindow(
            UUID tenantId, UUID branchId, Instant windowStart, Instant windowEnd
    ) {
        return store.findBranchShiftsInRange(tenantId, branchId, windowStart, windowEnd).stream()
                .map(s -> new RosterPairDto(
                        s.userId(), s.id(), s.branchId(), s.scheduledStartAt(), s.scheduledEndAt(),
                        "CANCELLED".equalsIgnoreCase(s.status())
                ))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isShiftActiveForUser(UUID tenantId, UUID userId, UUID shiftId) {
        return store.findWorkShiftById(tenantId, shiftId)
                .filter(s -> s.userId().equals(userId))
                .filter(s -> !"CANCELLED".equalsIgnoreCase(s.status()))
                .isPresent();
    }

    @Override
    @Transactional
    public void reassignShift(UUID tenantId, UUID shiftId, UUID newUserId, long expectedVersion) {
        WorkShift shift = store.findWorkShiftById(tenantId, shiftId)
                .orElseThrow(() -> AppException.notFound("SHIFT_NOT_FOUND", "Không tìm thấy ca làm việc."));
        if ("CANCELLED".equalsIgnoreCase(shift.status())) {
            throw AppException.unprocessable("SHIFT_CANCELLED", "Ca làm việc đã bị hủy, không thể đổi ca.");
        }
        Instant guardStart = shift.scheduledStartAt().minus(24, ChronoUnit.HOURS);
        Instant guardEnd = shift.scheduledEndAt().plus(24, ChronoUnit.HOURS);
        List<WorkShift> targetShifts = store.findUserShiftsInRange(tenantId, newUserId, guardStart, guardEnd).stream()
                .filter(s -> !s.id().equals(shiftId))
                .toList();
        if (ShiftOverlapPolicy.hasOverlap(shift.scheduledStartAt(), shift.scheduledEndAt(), targetShifts)) {
            throw AppException.conflict("SHIFT_OVERLAP", "Nhân sự nhận ca đã có ca làm việc trùng thời gian.");
        }
        if (ShiftOverlapPolicy.violatesClopeningGuard(shift.scheduledStartAt(), shift.scheduledEndAt(), targetShifts, DEFAULT_ZONE)) {
            throw AppException.conflict("CLOPENING_VIOLATION", "Nhân sự nhận ca không đủ 8 giờ nghỉ giữa ca đêm và ca kế tiếp.");
        }
        store.reassignWorkShift(tenantId, shiftId, newUserId, expectedVersion);
    }

    @Override
    @Transactional
    public void markSwapStatus(UUID tenantId, UUID swapId, String status) {
        store.updateShiftSwapStatus(tenantId, swapId, status);
    }
}
