package com.smartattendance.modules.payroll;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.smartattendance.modules.payroll.internal.domain.*;
import com.smartattendance.modules.payroll.internal.domain.WorkIntervals.Span;
import static com.smartattendance.modules.payroll.internal.domain.PremiumPay.Day.*;

class PayrollCalculationTest {
    BigDecimal rate = BigDecimal.valueOf(40000);
    @Test void monthlyAndShift() {
        assertEquals(11454545, Payslip.round(MonthlyFixedPay.amount(BigDecimal.valueOf(12000000),168*3600,176*3600)).intValueExact());
        assertEquals(12000000, MonthlyFixedPay.amount(BigDecimal.valueOf(12000000),176,176).intValueExact());
        assertThrows(IllegalArgumentException.class, () -> MonthlyFixedPay.amount(rate,1,0));
        assertEquals(0,HourlyShiftPay.roundQuarter(449));
        assertEquals(900,HourlyShiftPay.roundQuarter(450));
        assertEquals(4989,Payslip.round(HourlyShiftPay.hourly(rate,449,true)).intValueExact());
        assertEquals(10000,HourlyShiftPay.hourly(rate,450,true).intValueExact());
        assertEquals(20000,HourlyShiftPay.flat(rate,1800,3600).intValueExact());
    }
    @Test void premiums() {
        for (var day : PremiumPay.Day.values()) {
            int i = day.ordinal();
            assertEquals(new int[]{150,200,300}[i],PremiumPay.percent(day,true,false,false));
            assertEquals(new int[]{200,270,390}[i],PremiumPay.percent(day,true,true,false));
            assertEquals(30,PremiumPay.percent(day,false,true,false));
        }
        assertEquals(210,PremiumPay.percent(NORMAL,true,true,true));
        assertEquals(312000,PremiumPay.amount(rate,7200,390).intValueExact());
    }
    @Test void splitAndMerge() {
        var t = Instant.parse("2026-12-01T21:59:00Z");
        var shift = new Span(t,t.plusSeconds(9*3600));
        var cuts = WorkIntervals.split(shift,ZoneOffset.UTC);
        assertEquals(4,cuts.size());
        assertEquals(28800,cuts.stream().filter(s -> s.night(ZoneOffset.UTC)).mapToLong(Span::seconds).sum());
        assertEquals(9*3600-120, WorkIntervals.subtract(shift,List.of(new Span(t,t.plusSeconds(90)),
                new Span(t.plusSeconds(60),t.plusSeconds(120)))).stream().mapToLong(Span::seconds).sum());
    }
}
