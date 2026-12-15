package com.smartattendance.modules.payroll.internal.domain;

import java.math.*;
import java.util.*;

public record Payslip(List<Line> lines) {
    public Payslip { lines=List.copyOf(lines); }
    public static BigDecimal round(BigDecimal value) { return value.setScale(0,RoundingMode.HALF_UP); }
    public record Line(String label, String source, BigDecimal amount, boolean deduction) {
        @Override public String toString() { return "Line[redacted]"; }
        public Line {
            if (source==null || source.isBlank() || label==null || label.isBlank() || amount.signum()<0)
                throw new IllegalArgumentException();
            amount=round(amount);
        }
    }
    private BigDecimal total(boolean deductions) {
        return lines.stream().filter(l -> l.deduction==deductions).map(Line::amount).reduce(BigDecimal.ZERO,BigDecimal::add);
    }
    public BigDecimal gross() { return total(false); }
    public BigDecimal deductions() { return total(true); }
    public BigDecimal net() { return gross().subtract(deductions()); }
}
