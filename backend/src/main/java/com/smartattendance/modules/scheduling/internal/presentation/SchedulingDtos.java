package com.smartattendance.modules.scheduling.internal.presentation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public final class SchedulingDtos {

    private SchedulingDtos() {}

    public record CreateShiftTemplateRequest(
            @NotBlank @Size(max = 120) String name,
            UUID branchId,
            String branchType,
            String shiftPattern,
            Integer minRestMinutesBetweenShifts,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime,
            boolean crossesMidnight,
            @NotBlank String breakPolicy,
            LocalTime breakStartTime,
            LocalTime breakEndTime,
            Integer maxBreakMinutes,
            Boolean heartbeatEnabled,
            Integer heartbeatIntervalMinutes,
            Integer lateGraceMinutes,
            Integer earlyLeaveGraceMinutes,
            Integer maxTempOutMinutes,
            Integer requiredWorkMinutes
    ) {}

    public record ShiftTemplateDto(
            String id,
            String branchId,
            String branchType,
            String name,
            String shiftPattern,
            int minRestMinutesBetweenShifts,
            String startTime,
            String endTime,
            boolean crossesMidnight,
            String breakPolicy,
            String breakStartTime,
            String breakEndTime,
            Integer maxBreakMinutes,
            boolean heartbeatEnabled,
            int heartbeatIntervalMinutes,
            Integer lateGraceMinutes,
            Integer earlyLeaveGraceMinutes,
            Integer maxTempOutMinutes,
            Integer requiredWorkMinutes
    ) {}

    public record RosterItemRequest(
            @NotNull UUID userId,
            @NotNull UUID branchId,
            UUID shiftTemplateId,
            @NotNull Instant scheduledStartAt,
            @NotNull Instant scheduledEndAt,
            @Size(max = 64) String assignedPosition,
            Boolean allowMultiPositionSameShift,
            Integer maxPositionsPerShift,
            Boolean allowMultiEmployeeSamePosition
    ) {}

    public record BulkRosterRequest(
            @NotEmpty @Size(max = 200) List<@Valid RosterItemRequest> items
    ) {}

    /**
     * Split Shift assignment with 2 customizable windows on the same operational day.
     * Both windows share a single splitGroupId and create 2 independent WorkShift segments.
     */
    public record AssignSplitShiftRequest(
            @NotNull UUID userId,
            @NotNull UUID branchId,
            UUID shiftTemplateId,
            @NotNull Instant segment1StartAt,
            @NotNull Instant segment1EndAt,
            @NotNull Instant segment2StartAt,
            @NotNull Instant segment2EndAt,
            @Size(max = 64) String assignedPosition
    ) {}

    public record WorkShiftDto(
            String id,
            String branchId,
            String userId,
            String employeeName,
            String employeeFullName,
            String assignedPosition,
            String shiftPattern,
            String title,
            String scheduledStartAt,
            String scheduledEndAt,
            boolean crossesMidnight,
            String breakPolicy,
            boolean heartbeatEnabled,
            String status,
            String splitGroupId
    ) {}

    public record WeeklyShiftItemDto(
            String id,
            int dayIndex,
            String dayLabel,
            String dateNumber,
            String title,
            String timeRange,
            String branchName,
            String status,
            String statusLabel,
            String note,
            boolean canSwap
    ) {}

    public record SwapCandidateDto(
            String id,
            String initials,
            String fullName,
            String availabilityNote,
            boolean preAgreed
    ) {}

    public record ShiftSwapSubmitRequest(
            String targetColleagueId,
            String targetColleagueName,
            @NotBlank @Size(max = 500) String reason
    ) {}

    public record ShiftSwapResponseDto(
            String id,
            String workShiftId,
            String targetColleagueId,
            String status,
            long version
    ) {}
}
