package com.smartattendance.modules.payroll.internal.application;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.smartattendance.modules.payroll.contracts.PayrollContextPort.*;
import com.smartattendance.modules.attendance.contracts.AttendancePayrollPort.*;
import com.smartattendance.modules.payroll.internal.application.Commands.*;

class PayrollEntitlementTest {
    @Test void crossingNightBoundaryPreservesActualMillisecondsInBaseAndPremium() {
        var start=first.atTime(21,59,59,500_000_000).toInstant(ZoneOffset.UTC);
        var end=start.plusMillis(1500);
        var id=UUID.randomUUID();
        var shift=new Shift(id,group,a,start,end,0,2,2,false,false,false,true,BigDecimal.valueOf(36000),
                List.of(),List.of(new DayRate(first,"NORMAL",false,0,0,0)),List.of());
        marks.put(id,new Session(user,a,id,start,end,"CHECKED_OUT",1,0,false,List.of()));
        var rate=rate(1,31,36000,Mode.HOURLY_SHIFT,Rule.ACTUAL_MINUTES);
        assertEquals(18,calculate(List.of(shift),List.of(rate),List.of()).calculate(marks,"v")
                .payslip().gross().intValueExact());
    }
    @Test void aggregateMillisecondsBeforeRoundingSplitShift() {
        var shifts=List.of(work(a,7,7,1,0),work(b,7,10,1,0));
        for (long secondSegment:List.of(225399L,225400L,225600L)) {
            for (var s:shifts) {
                var end=s.start().plusMillis(s.branch().equals(a)?224600L:secondSegment);
                marks.put(s.id(),new Session(user,s.branch(),s.id(),s.start(),end,"CHECKED_OUT",1,0,false,List.of()));
            }
            var confirmed=shifts.stream().map(s->new Shift(s.id(),s.group(),s.branch(),s.start(),s.end(),
                0,7200,3600,false,false,false,true,null,List.of(),List.of(),List.of())).toList();
            for (var rule:List.of(Rule.ROUND_15_MIN,Rule.ACTUAL_MINUTES)) {
                var policy=rate(1,31,36000,Mode.HOURLY_SHIFT,rule);
                var slip=calculate(confirmed,List.of(policy),List.of()).calculate(marks,"v");
                long expected=rule==Rule.ROUND_15_MIN && secondSegment>=225400 ? 9000 : Math.round((224600+secondSegment)/100.0);
                assertEquals(expected,slip.payslip().gross().longValueExact(),rule+" "+secondSegment);
            }
        }
    }
    final UUID user=UUID.randomUUID(), a=UUID.randomUUID(), b=UUID.randomUUID(), group=UUID.randomUUID();
    final LocalDate first=LocalDate.of(2026,12,1);
    final Map<UUID,Session> marks=new HashMap<>();

    Shift work(UUID branch,int day,int hour,int hours,int missed) {
        var id=UUID.randomUUID();
        var start=first.withDayOfMonth(day).atTime(hour,0).toInstant(ZoneOffset.UTC);
        var end=start.plusSeconds(3600L*hours);
        marks.put(id,new Session(user,branch,id,start.plusSeconds(missed),end,"CHECKED_OUT",1,missed/60,false,List.of()));
        return new Shift(id,group,branch,start,end,20*8*3600,8*3600,hours*3600,false,false,false,
                missed>0,null,List.of(),List.of(),List.of());
    }
    Ledger.Rate rate(int from,int to,long amount,Mode mode,Rule rule) {
        return new Ledger.Rate(UUID.randomUUID(),1,new Policy("test",mode,BigDecimal.valueOf(amount),rule,
                first.withDayOfMonth(from),first.withDayOfMonth(to),List.of(user),0L));
    }
    Calculation calculate(List<Shift> shifts,List<Ledger.Rate> rates,List<Adjustment> extras) {
        String mode=rates.get(0).policy().employmentType().name();
        var cycle=new Cycle(user,a,first,first.plusDays(30),first.plusDays(31),mode,shifts,extras,List.of());
        return new Calculation(ZoneOffset.UTC,cycle,rates);
    }
    @Test void midMonthHireChangeAndDepartureUseFullMonthDenominator() {
        var start=rate(10,15,12000000,Mode.MONTHLY_FIXED,Rule.ACTUAL_MINUTES);
        var end=rate(16,20,16000000,Mode.MONTHLY_FIXED,Rule.ACTUAL_MINUTES);
        var shifts=List.of(work(a,10,8,8,0),work(b,16,8,8,3600));
        var slip=calculate(shifts,List.of(start,end),List.of()).calculate(marks,"v");
        assertEquals(600000+700000,slip.payslip().gross().intValueExact());
        assertEquals(Set.of(a,b),slip.branches());
        assertEquals(2,slip.payslip().lines().size());
        assertNull(calculate(shifts,List.of(start),List.of()).calculate(marks,"v"));
        assertNull(calculate(shifts,List.of(start,end,end),List.of()).calculate(marks,"v"));
    }
    @Test void splitShiftOneFeeTwoBranchesAndConfirmedShortfall() {
        var p=rate(1,31,320000,Mode.HOURLY_SHIFT,Rule.PER_SHIFT_FLAT);
        var s=List.of(work(a,7,7,4,0),work(b,7,15,4,3600));
        var slip=calculate(s,List.of(p),List.of()).calculate(marks,"v");
        assertEquals(280000,slip.payslip().gross().intValueExact());
        assertEquals(2,slip.entries().size());
    }
    @Test void compensationCannotBeCountedTwiceFromSameSource() {
        var p=rate(1,31,40000,Mode.HOURLY_SHIFT,Rule.ACTUAL_MINUTES);
        var extra=new Adjustment("approval-1","Bonus",BigDecimal.valueOf(100000),false);
        var calc=calculate(List.of(work(a,7,7,4,0)),List.of(p),List.of(extra,extra));
        assertNull(calc.calculate(marks,"v"));
        assertFalse(calc.issues.isEmpty());
    }
    @Test void policyAndAmountsMustNotLeakViaDiagnosticStrings() {
        var p=rate(1,31,12345678,Mode.MONTHLY_FIXED,Rule.ACTUAL_MINUTES);
        var slip=calculate(List.of(work(a,10,8,8,0)),List.of(p),List.of()).calculate(marks,"v");
        assertFalse(p.toString().contains("12345678"));
        assertFalse(slip.toString().contains(user.toString()));
        assertFalse(slip.payslip().toString().contains("617284"));
    }
}
