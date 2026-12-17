package com.smartattendance.mobile.features.attendance;

import com.smartattendance.mobile.core.security.SecureSessionManager;

// Implements: BR-001 / BR-005. Keep the scan bound to the session selected at launch.
record CheckOutSession(String serverId, String clientId, String branchId) {
    static CheckOutSession current(SecureSessionManager session) {
        return new CheckOutSession(session.getActiveSessionId(),
                session.getActiveClientSessionId(), session.getActiveBranchId());
    }

    boolean matches(CheckOutSession active) {
        if (branchId == null || branchId.isEmpty() || !branchId.equals(active.branchId)) return false;
        // Offline check-in may acquire its server ID while the camera is open.
        if (clientId != null && !clientId.isEmpty()) {
            return clientId.equals(active.clientId)
                    && (serverId == null || serverId.isEmpty() || serverId.equals(active.serverId));
        }
        return serverId != null && !serverId.isEmpty() && serverId.equals(active.serverId);
    }
}
