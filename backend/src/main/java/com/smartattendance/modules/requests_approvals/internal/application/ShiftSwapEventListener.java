package com.smartattendance.modules.requests_approvals.internal.application;

import com.smartattendance.modules.requests_approvals.contracts.RequestApprovalPort;
import com.smartattendance.modules.scheduling.contracts.ShiftSwapRequestedEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Listens synchronously within scheduling's transaction to enqueue a PENDING SHIFT_SWAP
 * approval item so managers see mobile shift-swap requests in GET /approvals/pending.
 */
@Component
@Profile("!dev-stub")
class ShiftSwapEventListener {

    private final RequestApprovalPort approvalPort;

    ShiftSwapEventListener(RequestApprovalPort approvalPort) {
        this.approvalPort = approvalPort;
    }

    @EventListener
    void onShiftSwapRequested(ShiftSwapRequestedEvent event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("summary", event.summary());
        payload.put("reason", event.reason());
        payload.put("workShiftId", event.workShiftId().toString());
        if (event.targetUserId() != null) {
            payload.put("targetUserId", event.targetUserId().toString());
        }
        payload.put("shiftVersion", event.shiftVersion());

        approvalPort.enqueueSystemRequest(
                event.tenantId(),
                event.requesterId(),
                "SHIFT_SWAP",
                event.swapId(),
                "SHIFT_SWAP:" + event.swapId(),
                payload
        );
    }
}
