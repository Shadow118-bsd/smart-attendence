package com.smartattendance.modules.payroll.contracts;

import java.util.*;

/** M2 verifies the current principal, session, channel and assignments on every call. */
public interface PayrollAccess {
    Actor current(boolean mobile);
    record Actor(UUID tenant, UUID user, String role, Set<UUID> branches, UUID linkedDevice) {
        public Actor {
            Objects.requireNonNull(tenant);
            Objects.requireNonNull(user);
            branches = Set.copyOf(branches);
        }
        public void web(Set<UUID> required, boolean policy) {
            if (!(policy ? Set.of("OWNER","ADMIN","ACCOUNTANT") : Set.of("OWNER","ADMIN","HR","ACCOUNTANT","MANAGER")).contains(role)
                    || branches.isEmpty() || !branches.containsAll(required)) throw new SecurityException();
        }
        public void mobile(UUID device) {
            if (device == null || !device.equals(linkedDevice)) throw new SecurityException();
        }
    }
}
