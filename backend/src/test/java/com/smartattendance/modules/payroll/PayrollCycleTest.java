package com.smartattendance.modules.payroll.internal.application;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.smartattendance.modules.payroll.contracts.PayrollContextPort.*;
import com.smartattendance.modules.attendance.contracts.AttendancePayrollPort.*;
import com.smartattendance.modules.payroll.internal.application.Commands.*;

class PayrollCycleTest {
    @Test void roundAcrossSundayOnlyOnce() {
        Instant boundary=date.plusDays(7).atStartOfDay(ZoneOffset.UTC).toInstant();
        var a=boundary.minusSeconds(480);
        var z=boundary.plusSeconds(480);
        var session=new Session(user,branch,id,a,z,"CHECKED_OUT",1,0,false,List.of());
        var shift=new Shift(id,id,branch,a,z,0,960,960,false,false,false,false,BigDecimal.valueOf(60000),
            List.of(),List.of(new DayRate(date.plusDays(6),"NORMAL",false,0,0,0),
            new DayRate(date.plusDays(7),"NORMAL",false,0,0,0)),List.of());
        var policy=new Policy("test",Mode.HOURLY_SHIFT,BigDecimal.valueOf(60000),Rule.ROUND_15_MIN,
            date,date.plusDays(13),List.of(user),0L);
        for (int d:List.of(0,7)) {
            var cycle=new Cycle(user,branch,date.plusDays(d),date.plusDays(d+6),date.plusDays(d+7),"HOURLY_SHIFT",
                List.of(shift),List.of(),List.of());
            var c=new Calculation(ZoneOffset.UTC,cycle,List.of(new Ledger.Rate(id,1,policy)));
            assertEquals(10400,c.calculate(Map.of(id,session),"v").payslip().net().intValueExact());
        }
    }
    @Test void flexibleWorkCannotAlsoEarnLeaveFromAnotherShift() {
        UUID second=UUID.randomUUID();
        var a=start.minusSeconds(14400);
        var first=new Shift(id,id,branch,a,start,0,14400,14400,false,false,true,false,BigDecimal.valueOf(40000),
            List.of(),List.of(new DayRate(date,"NORMAL",false,0,0,0),new DayRate(date.plusDays(1),"NORMAL",false,0,0,0)),List.of());
        var next=new Shift(second,second,branch,start,start.plusSeconds(14400),0,14400,14400,true,false,false,false,null,
            List.of(new Window(start,start.plusSeconds(14400),Kind.PAID_LEAVE)),List.of(),List.of());
        var cycle=new Cycle(user,branch,date,date.plusDays(6),date.plusDays(7),"HOURLY_SHIFT",
            List.of(first,next),List.of(),List.of());
        var policy=new Policy("test",Mode.HOURLY_SHIFT,BigDecimal.valueOf(40000),Rule.ACTUAL_MINUTES,
            date,date.plusDays(6),List.of(user),0L);
        var c=new Calculation(ZoneOffset.UTC,cycle,List.of(new Ledger.Rate(id,1,policy)));
        var session=new Session(user,branch,id,start,start.plusSeconds(14400),"CHECKED_OUT",1,0,false,List.of());
        assertNull(c.calculate(Map.of(id,session),"v"));
    }
    final LocalDate date=LocalDate.of(2026,12,7);
    final Instant start=date.atTime(21,0).toInstant(ZoneOffset.UTC);
    final UUID user=UUID.randomUUID(),branch=UUID.randomUUID(),id=UUID.randomUUID();

    Calculation calc(List<Window> windows,boolean excused,boolean confirmed,List<Adjustment> adjustments) {
        var shift=new Shift(id,id,branch,start,start.plusSeconds(14400),0,14400,14400,excused,false,
            false,confirmed,BigDecimal.valueOf(40000),windows,List.of(new DayRate(date,"NORMAL",false,0,0,0),
            new DayRate(date.plusDays(1),"HOLIDAY",false,0,0,0)),List.of());
        var cycle=new Cycle(user,branch,date,date.plusDays(6),date.plusDays(7),"HOURLY_SHIFT",
            List.of(shift),adjustments,List.of());
        var policy=new Policy("test",Mode.HOURLY_SHIFT,BigDecimal.valueOf(40000),Rule.ACTUAL_MINUTES,
            date,date.plusDays(6),List.of(user),0L);
        return new Calculation(ZoneOffset.UTC,cycle,List.of(new Ledger.Rate(id,1,policy)));
    }
    @Test void verifiedNightHolidayOvertimeAndDeduction() {
        var c=calc(List.of(new Window(start.plusSeconds(14400),start.plusSeconds(21600),Kind.OT)),false,false,
                List.of(new Adjustment("tax","Thuế",BigDecimal.valueOf(10000),true)));
        var s=new Session(user,branch,id,start,start.plusSeconds(21600),"CHECKED_OUT",1,5,false,List.of());
        var slip=c.calculate(Map.of(id,s),"v").payslip();
        assertEquals(160000+36000+312000-10000,slip.net().intValueExact());
    }
    @Test void earlyScanEarnsSameRegularPayAsScheduledStart() {
        var end = start.plusSeconds(14400);
        var onTime = new Session(user,branch,id,start,end,"CHECKED_OUT",1,0,false,List.of());
        var early = new Session(user,branch,id,start.minusSeconds(900),end,"CHECKED_OUT",1,0,false,List.of());
        var expected = calc(List.of(),false,false,List.of()).calculate(Map.of(id,onTime),"v");
        var actual = calc(List.of(),false,false,List.of()).calculate(Map.of(id,early),"v");
        assertEquals(expected.payslip().net(), actual.payslip().net());
        var approved = new Window(start.minusSeconds(900), start, Kind.OT);
        var withOt = calc(List.of(approved),false,false,List.of()).calculate(Map.of(id,early),"v");
        assertTrue(withOt.payslip().net().compareTo(actual.payslip().net()) > 0);
    }

    @Test void confirmedLeaveAndMissingData() {
        var leave=new Window(start,start.plusSeconds(14400),Kind.PAID_LEAVE);
        var c=calc(List.of(leave,leave),true,false,List.of());
        assertEquals(160000,c.calculate(Map.of(),"v").payslip().net().intValueExact());
        assertNull(calc(List.of(),false,false,List.of()).calculate(Map.of(),"v"));
        assertNull(calc(List.of(leave),true,false,null).calculate(Map.of(),"v"));
        assertNull(calc(List.of(),false,false,List.of()).calculate(Map.of(id,
            new Session(user,branch,id,start,start.plusSeconds(3600),"CHECKED_OUT",1,0,false,List.of())),"v"));
    }
    @Test void simultaneousLeaveAndWorkCannotHideUnconfirmedOvertime() {
        var s=new Session(user,branch,id,start,start.plusSeconds(18000),"CHECKED_OUT",1,0,false,List.of());
        assertNull(calc(List.of(),false,true,List.of()).calculate(Map.of(id,s),"v"));
    }
    @Test void explicitUnpaidAbsenceStillNeedsPolicyAndKeepsBranch() {
        var result=calc(List.of(),true,true,List.of()).calculate(Map.of(),"v");
        assertEquals(0,result.payslip().net().signum());
        assertEquals(Set.of(branch),result.branches());
    }
    @Test void contradictoryAbsenceCannotIssue() {
        var session=new Session(user,branch,id,start,start.plusSeconds(14400),"CHECKED_OUT",1,0,false,List.of());
        assertNull(calc(List.of(),true,true,List.of()).calculate(Map.of(id,session),"v"));
    }
    @Test void missingDayTypeBlocksOnlyThisEmployee() {
        var shift=new Shift(id,id,branch,start,start.plusSeconds(14400),0,14400,14400,false,false,
            false,false,BigDecimal.valueOf(40000),List.of(),List.of(new DayRate(date,"UNKNOWN",false,0,0,0)),List.of());
        var cycle=new Cycle(user,branch,date,date.plusDays(6),date.plusDays(7),"HOURLY_SHIFT",
            List.of(shift),List.of(),List.of());
        var policy=new Policy("test",Mode.HOURLY_SHIFT,BigDecimal.valueOf(40000),Rule.ACTUAL_MINUTES,
            date,date.plusDays(6),List.of(user),0L);
        var c=new Calculation(ZoneOffset.UTC,cycle,List.of(new Ledger.Rate(id,1,policy)));
        var session=new Session(user,branch,id,start,start.plusSeconds(14400),"CHECKED_OUT",1,0,false,List.of());
        assertNull(c.calculate(Map.of(id,session),"v"));
        assertFalse(c.issues.isEmpty());
    }
}
