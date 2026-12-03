package com.smartattendance.mobile;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.features.attendance.AttendanceCorrectionRepository;
import com.smartattendance.mobile.features.attendance.InOutHistoryActivity;
import com.smartattendance.mobile.features.payroll.PayrollDisplayFormatter;
import com.smartattendance.mobile.features.requests.RequestMenuActivity;

import org.junit.Test;

import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class Slice3MobileTest {

    @Test
    public void correctionValidation_requiresReasonAndTimestamp() {
        assertNotNull(AttendanceCorrectionRepository.validateCorrectionInput("", null, "2026-12-03T22:00:00+07:00"));
        assertNotNull(AttendanceCorrectionRepository.validateCorrectionInput("Mất điện", "", ""));
        assertNull(AttendanceCorrectionRepository.validateCorrectionInput("Quán mất điện quên checkout", null, "2026-12-03T22:00:00+07:00"));
    }

    @Test
    public void payrollFormatter_rendersCafeHourlyShiftWithNightAllowance() {
        Slice3Api.PayslipDto cafeSlip = new Slice3Api.PayslipDto();
        cafeSlip.employmentType = "HOURLY_SHIFT";
        cafeSlip.baseRateOrSalary = new BigDecimal("30000");
        cafeSlip.regularMinutes = 6720; // 112h
        cafeSlip.nightMinutes = 960;    // 16h
        cafeSlip.netAmount = new BigDecimal("3504000");

        PayrollDisplayFormatter.FormattedPayslip formatted = PayrollDisplayFormatter.format(cafeSlip);
        assertTrue(formatted.modeBadge.contains("theo giờ"));
        assertTrue(formatted.workBreakdownLine.contains("112h"));
        assertTrue(formatted.workBreakdownLine.contains("16h"));
        assertEquals("30.000 đ/giờ", formatted.rateLabel);
        assertEquals("3.504.000 đ", formatted.netPayLabel);
    }

    @Test
    public void payrollFormatter_rendersOfficeMonthlyFixedWithOt() {
        Slice3Api.PayslipDto officeSlip = new Slice3Api.PayslipDto();
        officeSlip.employmentType = "MONTHLY_FIXED";
        officeSlip.baseRateOrSalary = new BigDecimal("18000000");
        officeSlip.regularMinutes = 10560; // 176h
        officeSlip.otMinutes = 240;        // 4h
        officeSlip.netAmount = new BigDecimal("18463636");

        PayrollDisplayFormatter.FormattedPayslip formatted = PayrollDisplayFormatter.format(officeSlip);
        assertTrue(formatted.modeBadge.contains("tháng cố định"));
        assertTrue(formatted.workBreakdownLine.contains("176h"));
        assertTrue(formatted.workBreakdownLine.contains("4h"));
        assertEquals("18.000.000 đ/tháng", formatted.rateLabel);
        assertEquals("18.463.636 đ", formatted.netPayLabel);
    }

    @Test
    public void apiEnvelope_parsesStubPayslipJsonMatchingContract() {
        String json = "{"
                + "\"success\":true,"
                + "\"data\":[{\"id\":\"ps-cafe-202612\",\"periodLabel\":\"12/2026\",\"employmentType\":\"HOURLY_SHIFT\","
                + "\"baseRateOrSalary\":30000,\"regularMinutes\":6720,\"otMinutes\":0,\"nightMinutes\":960,"
                + "\"grossAmount\":3504000,\"deductionAmount\":0,\"netAmount\":3504000,\"status\":\"LOCKED\"}]"
                + "}";
        Type type = new TypeToken<ApiEnvelope<List<Slice3Api.PayslipDto>>>() {}.getType();
        ApiEnvelope<List<Slice3Api.PayslipDto>> env = new Gson().fromJson(json, type);

        assertTrue(env.success);
        assertEquals(1, env.data.size());
        assertEquals("HOURLY_SHIFT", env.data.get(0).employmentType);
        assertEquals(960, env.data.get(0).nightMinutes);
    }

    @Test
    public void uxCopy_translatesInternalEnumsToHumanVietnameseLabels() {
        assertEquals("Vào ca làm việc", InOutHistoryActivity.humanActionLabel("CHECK_IN"));
        assertEquals("Bắt đầu nghỉ giữa ca", InOutHistoryActivity.humanActionLabel("BREAK_START"));
        assertEquals("Đổi ca làm việc", RequestMenuActivity.humanType("SHIFT_SWAP"));
        assertEquals("Đã duyệt", RequestMenuActivity.humanStatus("APPROVED"));
        assertEquals("Chờ duyệt", RequestMenuActivity.humanStatus("PENDING"));
    }
}
