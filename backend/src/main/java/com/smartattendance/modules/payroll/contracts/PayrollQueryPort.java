package com.smartattendance.modules.payroll.contracts;

import java.time.*;
import java.math.BigDecimal;
import java.util.*;

public interface PayrollQueryPort {
    /** For trusted checkout and correction workflows under the same transaction and attendance lock. */
    boolean locked(UUID tenant, UUID user, UUID shift);
    List<Report> report(LocalDate from,LocalDate to,UUID branch);
    /** Partial reports retain a reconciliation reference. Never sum a whole slip into a filtered slice. */
    record Report(UUID employeeId, UUID managingBranch, UUID payslipId, Slip completeSlip, List<Entry> entries) {
        public Report { entries=List.copyOf(entries); }
        @Override public String toString() { return "Report[redacted]"; }
    }
    record Slip(UUID id,String periodLabel,String employmentType,BigDecimal baseRateOrSalary,
                int regularMinutes,int otMinutes,int nightMinutes,BigDecimal grossAmount,
                BigDecimal deductionAmount,BigDecimal netAmount,String status) {
        @Override public String toString() { return "Slip[redacted]"; }
    }
    record Entry(LocalDate date,UUID shift,UUID branch,Instant start,Instant end,long regularSeconds,
                 long otSeconds,long nightSeconds,int lateMinutes,UUID policy,long version,String kind) {}
}
