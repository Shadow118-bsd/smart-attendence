package com.smartattendance.modules.attendance.contracts;

import java.time.Instant;
import java.util.*;

public interface AttendancePayrollPort {
    void lock(UUID tenant, UUID user);
    Map<UUID, Session> sessions(UUID tenant, Set<UUID> shifts);
    record Interval(Instant start, Instant end, String kind) {}
    record Session(UUID user, UUID branch, UUID session, Instant start, Instant end, String status,
                   long version, int lateMinutes, boolean pending, List<Interval> intervals) {
        public Session { intervals=List.copyOf(intervals); }
        public String issue() {
            if (pending) return "PENDING";
            if (start==null || end==null || !end.isAfter(start) || !"CHECKED_OUT".equals(status)) return "MISSING_MARK";
            return null;
        }
    }
}
