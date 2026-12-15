package com.smartattendance.modules.payroll.internal.domain;

import java.math.*;

public final class MonthlyFixedPay {
    private MonthlyFixedPay() {}
    public static BigDecimal amount(BigDecimal salary,long paid,long standard) {
        if (standard<=0 || paid<0) throw new IllegalArgumentException();
        return salary.multiply(BigDecimal.valueOf(paid)).divide(BigDecimal.valueOf(standard),MathContext.DECIMAL128);
    }
}
