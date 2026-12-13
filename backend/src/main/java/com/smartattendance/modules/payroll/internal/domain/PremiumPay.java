package com.smartattendance.modules.payroll.internal.domain;

import java.math.BigDecimal;

public final class PremiumPay {
    private PremiumPay() {}
    public enum Day { NORMAL, WEEKLY_REST, HOLIDAY }
    public static int percent(Day day,boolean overtime,boolean night,boolean prior) {
        if (!overtime) return night?30:0;
        return switch(day) {
            case NORMAL -> night?(prior?210:200):150;
            case WEEKLY_REST -> night?270:200;
            case HOLIDAY -> night?390:300;
        };
    }
    public static BigDecimal amount(BigDecimal hourly,long seconds,int percent) {
        return amountMillis(hourly,Math.multiplyExact(seconds,1000),percent);
    }
    public static BigDecimal amountMillis(BigDecimal hourly,long millis,int percent) {
        return MonthlyFixedPay.amount(hourly.multiply(BigDecimal.valueOf(percent)),millis,360_000_000);
    }
}
