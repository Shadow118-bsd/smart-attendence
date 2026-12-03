package com.smartattendance.stub;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev-stub")
class Slice3StubControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void correction_optimisticLockingApproval_and_dualModePayroll() throws Exception {
        // 1. Login Cafe employee & Manager
        String empToken = loginAndGetToken("cafe_emp@demo.vn");
        String mgrToken = loginAndGetToken("manager@demo.vn");

        // 2. Employee submits Attendance Correction
        MvcResult corrRes = mockMvc.perform(post("/api/v1/attendance/corrections")
                        .header("Authorization", "Bearer " + empToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientSessionId\":\"cli-01\",\"requestedCheckOut\":\"2026-12-03T22:00:00+07:00\",\"reason\":\"Quán mất điện quên checkout\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.requestType").value("CORRECTION"))
                .andExpect(jsonPath("$.data.version").value(0))
                .andReturn();
        String corrId = objectMapper.readTree(corrRes.getResponse().getContentAsString()).at("/data/id").asText();

        // 3. Employee cannot view pending approvals or decide -> 403 FORBIDDEN
        mockMvc.perform(get("/api/v1/approvals/pending")
                        .header("Authorization", "Bearer " + empToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/approvals/" + corrId + "/decision")
                        .header("Authorization", "Bearer " + empToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\",\"expectedVersion\":0,\"comment\":\"self\"}"))
                .andExpect(status().isForbidden());

        // 4. Stale expectedVersion -> 409 OPTIMISTIC_LOCK_CONFLICT
        mockMvc.perform(post("/api/v1/approvals/" + corrId + "/decision")
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\",\"expectedVersion\":99,\"comment\":\"stale\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        // 5. Manager approves with expectedVersion=0 -> version increments to 1
        mockMvc.perform(post("/api/v1/approvals/" + corrId + "/decision")
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\",\"expectedVersion\":0,\"comment\":\"Đã đối soát camera\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.version").value(1));

        // 6. Dual-Mode Payroll: Cafe Employee gets HOURLY_SHIFT, Office Manager gets MONTHLY_FIXED
        mockMvc.perform(get("/api/v1/payroll/my-payslips")
                        .header("Authorization", "Bearer " + empToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].employmentType").value("HOURLY_SHIFT"))
                .andExpect(jsonPath("$.data[0].nightMinutes").value(960));

        mockMvc.perform(get("/api/v1/payroll/my-payslips")
                        .header("Authorization", "Bearer " + mgrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].employmentType").value("MONTHLY_FIXED"))
                .andExpect(jsonPath("$.data[0].otMinutes").value(240));
    }

    private String loginAndGetToken(String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).at("/data/accessToken").asText();
    }
}
