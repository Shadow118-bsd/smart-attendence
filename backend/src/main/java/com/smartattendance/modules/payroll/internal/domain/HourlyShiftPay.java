package com.smartattendance.modules.payroll.internal.domain;

import java.math.BigDecimal;

public final class HourlyShiftPay {
    private HourlyShiftPay() {}
    public static long roundQuarter(long seconds) { return roundQuarterMillis(Math.multiplyExact(seconds,1000))/1000; }
    private static long roundQuarterMillis(long millis) { return (millis+450_000)/900_000*900_000; }
    public static BigDecimal hourly(BigDecimal rate,long seconds,boolean rounded) {
        return hourlyMillis(rate,Math.multiplyExact(seconds,1000),rounded);
    }
    public static BigDecimal hourlyMillis(BigDecimal rate,long millis,boolean rounded) {
        return MonthlyFixedPay.amount(rate,rounded?Math.max(millis,roundQuarterMillis(millis)):millis,3_600_000);
    }
    public static BigDecimal flat(BigDecimal rate,long paid,long standard) {
        return MonthlyFixedPay.amount(rate,Math.min(paid,standard),standard);
    }
}
