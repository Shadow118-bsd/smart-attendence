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

    static boolean accepts(String outcome, String requested, String returned) {
        return ("CHECKED_OUT".equals(outcome) || "PENDING_REVIEW".equals(outcome))
                && present(returned) && (!present(requested) || requested.equals(returned));
    }
}
