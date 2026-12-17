package com.smartattendance.mobile.core.sync;

// Implements: BR-001 / TC-010. A queued session may acquire its server ID later.
public final class CheckoutPolicy {
    private CheckoutPolicy() {}

    private static boolean present(String id) { return id != null && !id.isEmpty(); }

    public static boolean same(String server, String client, String activeServer, String activeClient) {
        boolean byServer = present(server) && present(activeServer);
        boolean byClient = present(client) && present(activeClient);
        return (byServer || byClient) && (!byServer || server.equals(activeServer))
                && (!byClient || client.equals(activeClient));
    }

    // Implements: BR-001 / FR-004. A fixed break can begin during an authorized absence.
    static boolean acceptsTemporary(String operation, String server, String client,
            String returnedServer, String returnedClient, String outcome, String status) {
        if (!"ACCEPTED".equals(outcome) || !present(returnedServer)
                || !same(server, client, returnedServer, returnedClient)) return false;
        return switch (operation) {
            case "TEMP_OUT" -> "TEMPORARILY_AWAY".equals(status);
            case "TEMP_IN" -> "PRESENT".equals(status) || "ON_BREAK".equals(status);
            default -> false;
        };
    }

    static boolean accepts(String outcome, String requested, String returned) {
        return ("CHECKED_OUT".equals(outcome) || "PENDING_REVIEW".equals(outcome))
                && present(returned) && (!present(requested) || requested.equals(returned));
    }
}
