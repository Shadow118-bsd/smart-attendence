package com.smartattendance.modules.payroll.internal.application;

import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import com.smartattendance.modules.payroll.contracts.*;
import com.smartattendance.modules.payroll.contracts.PayrollAccess.Actor;
import com.smartattendance.modules.payroll.contracts.PayrollContextPort.*;
import com.smartattendance.modules.payroll.internal.application.Commands.*;
import com.smartattendance.modules.payroll.internal.domain.Payslip;
import com.smartattendance.modules.payroll.contracts.PayrollQueryPort.*;

public interface Ledger {
    record Rate(UUID id,long version,Policy policy) {}
    record Saved(UUID id,UUID user,UUID managingBranch,LocalDate from,LocalDate to,String mode,BigDecimal base,
                 List<Entry> entries,Payslip payslip,String revision) {
        public Saved { entries=List.copyOf(entries); }
        @Override public String toString() { return "Saved[redacted]"; }
        public Set<UUID> branches() {
            Set<UUID> ids=new HashSet<>();
            ids.add(managingBranch);
            entries.forEach(e -> ids.add(e.branch()));
            return ids;
        }
    }
    record History(Saved saved,String status) {}
    record Receipt(Set<UUID> branches,UUID id,long count) {
        public Receipt { branches=Set.copyOf(branches); }
    }
    record Request(Actor actor,String operation,UUID key,Object body) {
        @Override public String toString() { return "Request[redacted]"; }
    }
    class Changed extends RuntimeException {}
    class Blocked extends RuntimeException {}
    String fingerprint(Object value);
    Receipt replay(Request req);
    void remember(Request req,Receipt receipt);
    Policy existing(UUID tenant, UUID id);
    void assign(UUID tenant, UUID id, Policy policy);
    Map<UUID,List<Rate>> rates(UUID tenant,Set<UUID> users,LocalDate from,LocalDate to);
    List<History> history(UUID tenant,UUID user,LocalDate from,LocalDate to);
    Set<UUID> reserved(UUID tenant,Set<UUID> users,LocalDate from,LocalDate to);
    record RunHeader(UUID id,LocalDate periodStart,LocalDate periodEnd,String status,long payslipCount,long version,Instant createdAt) {}
    void save(UUID tenant,UUID run,Run period,List<Saved> slips);
    boolean locked(UUID tenant,UUID user,UUID shift);
    default List<RunHeader> runs(UUID tenant) { return List.of(); }
    default RunHeader markPaid(UUID tenant,UUID runId) { throw new Blocked(); }
}
