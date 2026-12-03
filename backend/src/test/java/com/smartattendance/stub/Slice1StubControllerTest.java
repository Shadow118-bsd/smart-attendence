package com.smartattendance.stub;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev-stub")
class Slice1StubControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void login_refresh_and_biometricEnroll_happyPath() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"cafe_emp@demo.vn\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.meta.mode").value("DEV_STUB_FOR_JOINT_TESTING"))
                .andExpect(jsonPath("$.data.user.role").value("EMPLOYEE"))
                .andExpect(jsonPath("$.data.user.employmentType").value("HOURLY_SHIFT"))
                .andExpect(jsonPath("$.data.assignedBranches[0].id").value("br-cafe-q1"))
                .andReturn();

        JsonNode root = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        String accessToken = root.at("/data/accessToken").asText();
        String refreshToken = root.at("/data/refreshToken").asText();

        // Refresh token rotation
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty());

        // Reusing old refresh token must fail 401
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("AUTH_TOKEN_EXPIRED"));

        // Employee cannot pin branch GPS/Wi-Fi -> 403 FORBIDDEN
        mockMvc.perform(put("/api/v1/branches/br-cafe-q1/location-wifi")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":10.77,\"longitude\":106.70,\"geofenceRadiusMeters\":120,\"approvedBssids\":[\"11:22:33:44:55:66\"]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        // Biometrics enroll passes with liveness + embedding
        mockMvc.perform(post("/api/v1/biometrics/enroll")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"livenessPassed\":true,\"faceEmbedding\":[0.12,-0.45,0.88],\"modelVersion\":\"mlkit-v1\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
    }

    @Test
    void manager_canPinBranchLocationWifi_and_simulate503Works() throws Exception {
        MvcResult mgrLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"manager@demo.vn\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.role").value("MANAGER"))
                .andReturn();

        String mgrToken = objectMapper.readTree(mgrLogin.getResponse().getContentAsString())
                .at("/data/accessToken").asText();

        mockMvc.perform(put("/api/v1/branches/br-cafe-q1/location-wifi")
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":10.7799,\"longitude\":106.7011,\"geofenceRadiusMeters\":100,\"approvedBssids\":[\"DE:AD:BE:EF:00:01\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.geofenceRadiusMeters").value(100))
                .andExpect(jsonPath("$.data.approvedBssids[0]").value("DE:AD:BE:EF:00:01"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-Simulate-Error", "503")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"manager@demo.vn\",\"password\":\"123456\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.retryable").value(true));

        // Manager is assigned only br-cafe-q1 and CANNOT edit br-office-hq (ABAC) or switch orgType
        mockMvc.perform(put("/api/v1/branches/br-office-hq/location-wifi")
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":10.78,\"longitude\":106.70,\"geofenceRadiusMeters\":100,\"approvedBssids\":[]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("BRANCH_ACCESS_DENIED"));

        mockMvc.perform(put("/api/v1/organizations/mode")
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgType\":\"OFFICE\"}"))
                .andExpect(status().isForbidden());

        // Login as OWNER to switch organization mode
        MvcResult ownLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"owner@demo.vn\",\"password\":\"123456\",\"clientPlatform\":\"WEB_ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.role").value("OWNER"))
                .andReturn();
        String ownToken = objectMapper.readTree(ownLogin.getResponse().getContentAsString())
                .at("/data/accessToken").asText();

        mockMvc.perform(put("/api/v1/organizations/mode")
                        .header("Authorization", "Bearer " + ownToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgType\":\"OFFICE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orgType").value("OFFICE"));

        // Restore default HYBRID mode for downstream tests
        mockMvc.perform(put("/api/v1/organizations/mode")
                        .header("Authorization", "Bearer " + ownToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgType\":\"HYBRID\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void webAdminLogin_blocksEmployeeRole_andUserProvisioningEnforcesRbac() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"office_emp@demo.vn\",\"password\":\"123456\",\"clientPlatform\":\"WEB_ADMIN\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("WEB_ADMIN_FORBIDDEN"));

        MvcResult hrLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"hr@demo.vn\",\"password\":\"123456\",\"clientPlatform\":\"WEB_ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.role").value("HR"))
                .andReturn();
        String hrToken = objectMapper.readTree(hrLogin.getResponse().getContentAsString())
                .at("/data/accessToken").asText();

        // HR cannot elevate to OWNER
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + hrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Test Owner\",\"email\":\"bad_owner@demo.vn\",\"role\":\"OWNER\"}"))
                .andExpect(status().isForbidden());

        // HR can create EMPLOYEE
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + hrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"New Barista\",\"email\":\"new_barista@demo.vn\",\"role\":\"EMPLOYEE\",\"employmentType\":\"HOURLY_SHIFT\",\"defaultBranchId\":\"br-cafe-q1\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.role").value("EMPLOYEE"));
    }
}
