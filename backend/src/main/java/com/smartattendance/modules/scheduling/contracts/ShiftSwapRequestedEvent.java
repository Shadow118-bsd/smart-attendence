package com.smartattendance.modules.scheduling.contracts;

import java.util.UUID;

/**
 * In-process domain event published inside scheduling's transaction when a colleague requests a shift swap,
 * allowing requests_approvals to enqueue a manager approval item without cyclic module dependencies.
 */
public record ShiftSwapRequestedEvent(
        UUID tenantId,
        UUID swapId,
        UUID workShiftId,
        UUID requesterId,
        UUID targetUserId,
        long shiftVersion,
        String summary,
        String reason
) {}
