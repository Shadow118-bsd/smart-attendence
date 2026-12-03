package com.smartattendance.mobile.features.payroll;

import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Chuẩn hóa hiển thị Bảng công & Phiếu lương cho 2 tệp khách hàng (FR-006):
 * - Công ty (MONTHLY_FIXED): Ngày công chuẩn, phút đi muộn, giờ OT, lương tháng
 * - Quán Cafe (HOURLY_SHIFT): Tổng giờ ca gãy, giờ ca đêm (+30%), đơn giá giờ
 */
public class PayrollDisplayFormatter {

    public static class FormattedPayslip {
        public final String modeBadge;
        public final String workBreakdownLine;
        public final String rateLabel;
        public final String netPayLabel;

        public FormattedPayslip(String modeBadge, String workBreakdownLine, String rateLabel, String netPayLabel) {
            this.modeBadge = modeBadge;
            this.workBreakdownLine = workBreakdownLine;
            this.rateLabel = rateLabel;
            this.netPayLabel = netPayLabel;
        }
    }

    public static FormattedPayslip format(Slice3Api.PayslipDto slip) {
        if (slip == null) {
            return new FormattedPayslip("N/A", "", "0 đ", "0 đ");
        }
        String regularHours = formatHours(slip.regularMinutes);
        String otHours = formatHours(slip.otMinutes);
        String nightHours = formatHours(slip.nightMinutes);
        String rateVnd = formatVnd(slip.baseRateOrSalary != null ? slip.baseRateOrSalary.longValue() : 0L);
        String netVnd = formatVnd(slip.netAmount != null ? slip.netAmount.longValue() : 0L);

        if (SecureSessionManager.isHourlyShiftWorker(slip.employmentType)) {
            return new FormattedPayslip(
                    "Lương theo giờ (Ca gãy / Cafe)",
                    "Giờ công: " + regularHours + " • Ca đêm (+30%): " + nightHours,
                    rateVnd + "/giờ",
                    netVnd
            );
        }

        return new FormattedPayslip(
                "Lương tháng cố định (Công ty)",
                "Công thường: " + regularHours + " • Tăng ca OT: " + otHours,
                rateVnd + "/tháng",
                netVnd
        );
    }

    public static String formatHours(int minutes) {
        int safe = Math.max(0, minutes);
        int h = safe / 60;
        int m = safe % 60;
        return m == 0 ? (h + "h") : (h + "h " + m + "p");
    }

    public static String formatVnd(long amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.US);
        symbols.setGroupingSeparator('.');
        DecimalFormat df = new DecimalFormat("#,###", symbols);
        return df.format(amount) + " đ";
    }
}
