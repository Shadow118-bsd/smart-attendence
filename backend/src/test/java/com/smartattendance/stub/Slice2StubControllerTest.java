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
class Slice2StubControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shifts_idempotentCheckIn_breakProtectsHeartbeat_and_checkOutClosesSession() throws Exception {
        // 1. Login Cafe employee
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"cafe_emp@demo.vn\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .at("/data/accessToken").asText();

        // 2. Get upcoming shifts (2 split shifts + 1 night shift)
        mockMvc.perform(get("/api/v1/shifts/my-upcoming")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[2].crossesMidnight").value(true));

        // 3. Check-in with clientSessionId + eventId
        String checkInBody = "{\"eventId\":\"evt-ci-001\",\"clientSessionId\":\"cli-sess-001\",\"workShiftId\":\"sh-cafe-night\",\"branchId\":\"br-cafe-q1\",\"clientTimestamp\":\"2026-12-03T22:00:00+07:00\",\"mockLocation\":false,\"livenessPassed\":true,\"faceScore\":0.92}";
        MvcResult ciRes = mockMvc.perform(post("/api/v1/attendance/check-in")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.idempotentReplay").value(false))
                .andExpect(jsonPath("$.data.breakPolicy").value("FLEXIBLE_DURATION"))
                .andReturn();
        String sessionId = objectMapper.readTree(ciRes.getResponse().getContentAsString())
                .at("/data/sessionId").asText();

        // 4. Duplicate eventId -> 200 OK idempotent replay with same sessionId
        mockMvc.perform(post("/api/v1/attendance/check-in")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sessionId").value(sessionId))
                .andExpect(jsonPath("$.data.idempotentReplay").value(true));

        // 5. Start Break using clientSessionId -> Heartbeat outside geofence stays ON_BREAK (no violation!)
        mockMvc.perform(post("/api/v1/attendance/break/start")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":\"evt-brk-1\",\"clientSessionId\":\"cli-sess-001\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ON_BREAK"));

        mockMvc.perform(post("/api/v1/attendance/heartbeat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":\"evt-hb-1\",\"clientSessionId\":\"cli-sess-001\",\"insideBranchGeofence\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ON_BREAK"));

        // 6. Check-out -> subsequent Heartbeat returns 409 SESSION_ALREADY_CLOSED
        mockMvc.perform(post("/api/v1/attendance/check-out")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":\"evt-co-1\",\"sessionId\":\"" + sessionId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CHECKED_OUT"));

        mockMvc.perform(post("/api/v1/attendance/heartbeat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":\"evt-hb-2\",\"sessionId\":\"" + sessionId + "\",\"insideBranchGeofence\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SESSION_ALREADY_CLOSED"));
    }
}
