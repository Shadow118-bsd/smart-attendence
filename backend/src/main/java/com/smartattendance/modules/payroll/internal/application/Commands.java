package com.smartattendance.modules.payroll.internal.application;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class Commands {
    private Commands() {}
    public static UUID key(String raw) {
        if (raw == null || raw.length()!=36) throw new IllegalArgumentException();
        UUID id = UUID.fromString(raw);
        if (!id.toString().equalsIgnoreCase(raw)) throw new IllegalArgumentException();
        return id;
    }
    public enum Mode { MONTHLY_FIXED, HOURLY_SHIFT }
    public enum Rule { ACTUAL_MINUTES, ROUND_15_MIN, PER_SHIFT_FLAT }

    private static void distinct(List<UUID> ids) {
        if (ids==null || ids.isEmpty() || ids.stream().anyMatch(Objects::isNull) || new HashSet<>(ids).size()!=ids.size())
            throw new IllegalArgumentException();
    }
    public record Run(LocalDate periodStart, LocalDate periodEnd, UUID branchId, String previewVersion,
                      List<UUID> employeeIds) {
        public Run { if (employeeIds!=null) employeeIds=List.copyOf(employeeIds); }
        @Override public List<UUID> employeeIds() { return employeeIds == null ? null : List.copyOf(employeeIds); }
        @JsonAnySetter public void unknown(String field, Object value) { throw new IllegalArgumentException(); }
        public void validate(boolean preview) {
            if (periodStart==null || periodEnd==null || !(periodStart.getDayOfWeek()==DayOfWeek.MONDAY
                    && periodEnd.equals(periodStart.plusDays(6)) || periodStart.getDayOfMonth()==1
                    && periodEnd.equals(YearMonth.from(periodStart).atEndOfMonth()))) throw new IllegalArgumentException();
            if (preview && (previewVersion!=null || employeeIds!=null)) throw new IllegalArgumentException();
            if (employeeIds!=null) {
                distinct(employeeIds);
                if (previewVersion==null || previewVersion.isBlank()) throw new IllegalArgumentException();
            }
        }
    }
    public record Policy(String name, Mode employmentType, BigDecimal baseRate, Rule roundingRule,
                         LocalDate effectiveFrom, LocalDate effectiveTo, List<UUID> employeeIds, Long version) {
        public Policy { if (employeeIds!=null) employeeIds=List.copyOf(employeeIds); }
        @Override public List<UUID> employeeIds() { return employeeIds == null ? null : List.copyOf(employeeIds); }
        @Override public String toString() { return "Policy[redacted]"; }
        @JsonAnySetter public void unknown(String field, Object value) { throw new IllegalArgumentException(); }
        public void validate() {
            distinct(employeeIds);
            if (name==null || name.isBlank() || name.length()>120 || employmentType==null || baseRate==null
                    || baseRate.signum()<0 || roundingRule==null || effectiveFrom==null || effectiveTo==null
                    || effectiveFrom.isAfter(effectiveTo) || version==null || version<0
                    || employmentType==Mode.MONTHLY_FIXED && roundingRule!=Rule.ACTUAL_MINUTES)
                throw new IllegalArgumentException();
        }
    }
}
