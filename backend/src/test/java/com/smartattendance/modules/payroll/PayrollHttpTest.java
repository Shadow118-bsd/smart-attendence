package com.smartattendance.modules.payroll;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.smartattendance.modules.payroll.internal.application.PayrollRunService;
import com.smartattendance.modules.payroll.internal.presentation.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.mockito.Mockito.*;

class PayrollHttpTest {
    @Test void envelope() throws Exception {
        var service=mock(PayrollRunService.class);
        var mvc=MockMvcBuilders.standaloneSetup(new PayrollController(Optional.of(service)))
            .setControllerAdvice(new PayrollErrors()).build();
        mvc.perform(post("/api/v1/payroll/runs").contentType("application/json")
                .content("{\"periodStart\":\"2026-12-01\",\"periodEnd\":\"2026-12-31\"}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.meta.requestId").exists());
        var device=UUID.randomUUID();
        mvc.perform(get("/api/v1/payroll/my-payslips").header("X-Device-Id",device))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data").isArray());
        when(service.slips(device)).thenThrow(new SecurityException("private"));
        mvc.perform(get("/api/v1/payroll/my-payslips").header("X-Device-Id",device))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }
}
