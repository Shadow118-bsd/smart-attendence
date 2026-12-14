package com.smartattendance.m2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartattendance.modules.biometrics.contracts.FaceEvidence;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-End Real PostgreSQL 16 + Real Spring Security + Real M2<->M3 Integration Test.
 * Uses NO test doubles: exercises real JwtAuthenticationFilter, Flyway V1..V7, M2 modules,
 * M2PlatformIntegrationConfiguration adapters, and real M3 Biometrics + Attendance controllers.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=${M3_TEST_POSTGRES_URL}",
        "spring.datasource.username=${M3_TEST_POSTGRES_USER:postgres}",
        "spring.datasource.password=${M3_TEST_POSTGRES_PASSWORD:}",
        "app.biometrics.enabled=true",
        "app.biometrics.model=fixture",
        "app.biometrics.dimensions=2",
        "app.biometrics.key-id=e2e-fixture",
        "app.biometrics.keys=e2e-fixture:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.security.jwt-secret=e2e_integration_test_jwt_secret_key_at_least_32_bytes_long"
})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "M3_TEST_POSTGRES_URL", matches = "jdbc:postgresql:.*")
class Module2AndM3IntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    @Test
    void fullEndToEndFlowAcrossModule2AndModule3OnRealPostgres() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        // 1. Onboard Tenant A (CAFE) -> creates OWNER + Branch A1
        JsonNode onboardA = postJson("/api/v1/organizations/onboarding", null, null, null, Map.of(
                "organizationName", "Cafe E2E " + suffix,
                "orgType", "CAFE",
                "branchName", "Cafe Q1 " + suffix,
                "branchType", "CAFE",
                "ownerName", "Chu Quan A",
                "ownerEmail", "owner_" + suffix + "@e2e.vn",
                "ownerPassword", "Secret@123"
        ), 201);

        String ownerToken = onboardA.at("/data/accessToken").asText();
        String branchA1 = onboardA.at("/data/assignedBranches/0/id").asText();
        String ownerUserId = onboardA.at("/data/user/id").asText();
        UUID tenantA = jdbc.queryForObject("SELECT tenant_id FROM users WHERE id = ?", UUID.class, UUID.fromString(ownerUserId));

        // Owner creates Branch A2 (OFFICE) & updates Branch A1 GPS + Wi-Fi BSSID
        JsonNode branchA2Node = postJson("/api/v1/branches", ownerToken, null, null, Map.of(
                "name", "Office HQ " + suffix,
                "address", "District 1",
                "latitude", 10.7800,
                "longitude", 106.7000,
                "geofenceRadiusMeters", 150,
                "branchType", "OFFICE",
                "approvedBssids", List.of("BB:22:33:44:55:66")
        ), 201);
        String branchA2 = branchA2Node.at("/data/id").asText();

        putJson("/api/v1/branches/" + branchA1 + "/location-wifi", ownerToken, Map.of(
                "latitude", 10.8000,
                "longitude", 106.7000,
                "geofenceRadiusMeters", 200,
                "approvedBssids", List.of("AA:11:22:33:44:55")
        ), 200);

        // 2. Owner provisions HR, Manager (Branch A1), and Barista Employee (Branch A1)
        String hrEmail = "hr_" + suffix + "@e2e.vn";
        String mgrEmail = "mgr_" + suffix + "@e2e.vn";
        String empEmail = "emp_" + suffix + "@e2e.vn";

        postJson("/api/v1/users", ownerToken, null, null, Map.of(
                "fullName", "HR E2E", "email", hrEmail, "password", "Secret@123",
                "role", "HR", "employmentType", "MONTHLY_FIXED", "defaultBranchId", branchA1
        ), 201);
        postJson("/api/v1/users", ownerToken, null, null, Map.of(
                "fullName", "Manager A1", "email", mgrEmail, "password", "Secret@123",
                "role", "MANAGER", "employmentType", "MONTHLY_FIXED", "defaultBranchId", branchA1
        ), 201);
        JsonNode empCreated = postJson("/api/v1/users", ownerToken, null, null, Map.of(
                "fullName", "Barista A1", "email", empEmail, "password", "Secret@123",
                "role", "EMPLOYEE", "employmentType", "HOURLY_SHIFT", "defaultBranchId", branchA1
        ), 201);
        UUID empUserId = UUID.fromString(empCreated.at("/data/id").asText());

        // 3. TC-008: EMPLOYEE blocked on WEB_ADMIN; HR blocked from creating OWNER; MANAGER blocked on org mode & other branch
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of(
                                "email", empEmail, "password", "Secret@123", "clientPlatform", "WEB_ADMIN"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("WEB_ADMIN_FORBIDDEN"));

        String hrToken = postJson("/api/v1/auth/login", null, null, null, Map.of(
                "email", hrEmail, "password", "Secret@123", "clientPlatform", "WEB_ADMIN"
        ), 200).at("/data/accessToken").asText();

        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + hrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of(
                                "fullName", "Rogue Owner", "email", "rogue_" + suffix + "@e2e.vn", "role", "OWNER"
                        ))))
                .andExpect(status().isForbidden());

        String mgrToken = postJson("/api/v1/auth/login", null, null, null, Map.of(
                "email", mgrEmail, "password", "Secret@123", "clientPlatform", "WEB_ADMIN"
        ), 200).at("/data/accessToken").asText();

        mockMvc.perform(put("/api/v1/organizations/mode")
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("orgType", "OFFICE"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/branches/" + branchA2 + "/location-wifi")
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of(
                                "latitude", 10.78, "longitude", 106.70, "geofenceRadiusMeters", 100, "approvedBssids", List.of()
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("BRANCH_ACCESS_DENIED"));

        // 4. TC-002: Onboard Tenant B -> Manager of Tenant A gets 403 FORBIDDEN on Tenant B's branch shifts
        JsonNode onboardB = postJson("/api/v1/organizations/onboarding", null, null, null, Map.of(
                "organizationName", "Company B " + suffix,
                "orgType", "OFFICE",
                "branchName", "Office B",
                "ownerName", "Owner B",
                "ownerEmail", "owner_b_" + suffix + "@e2e.vn",
                "ownerPassword", "Secret@123"
        ), 201);
        String branchOfTenantB = onboardB.at("/data/assignedBranches/0/id").asText();

        mockMvc.perform(get("/api/v1/branches/" + branchOfTenantB + "/shifts")
                        .header("Authorization", "Bearer " + mgrToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        // 5. Mobile Employee Login with real EC P-256 devicePublicKey + Device Binding + Refresh Rotation & Reuse Detection
        KeyPair deviceKeyPair = generateEcP256();
        String devicePubSpki = Base64.getUrlEncoder().withoutPadding().encodeToString(deviceKeyPair.getPublic().getEncoded());
        UUID deviceId = UUID.randomUUID();

        JsonNode empLogin = postJson("/api/v1/auth/login", null, deviceId.toString(), null, Map.of(
                "email", empEmail, "password", "Secret@123", "clientPlatform", "MOBILE", "devicePublicKey", devicePubSpki
        ), 200);
        String empToken = empLogin.at("/data/accessToken").asText();
        String empRefresh1 = empLogin.at("/data/refreshToken").asText();

        // Different device blocked with 403 DEVICE_MISMATCH
        mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-Device-Id", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of(
                                "email", empEmail, "password", "Secret@123", "clientPlatform", "MOBILE"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("DEVICE_MISMATCH"));

        // Refresh rotation succeeds, then reusing old refresh token triggers reuse detection (revokes new token too!)
        JsonNode rotated = postJson("/api/v1/auth/refresh", null, null, null, Map.of("refreshToken", empRefresh1), 200);
        String empRefresh2 = rotated.at("/data/refreshToken").asText();

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("refreshToken", empRefresh1))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("AUTH_TOKEN_EXPIRED"));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("refreshToken", empRefresh2))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("AUTH_TOKEN_EXPIRED"));

        // 6. Manager creates ShiftTemplate (with V2 shiftPattern & minRestMinutes) & assigns WorkShift; overlapping returns 409
        JsonNode tplNode = postJson("/api/v1/shifts/templates", mgrToken, null, null, Map.of(
                "name", "Ca Sang Cafe",
                "branchId", branchA1,
                "shiftPattern", "SPLIT_SHIFT",
                "minRestMinutesBetweenShifts", 480,
                "startTime", "07:00:00",
                "endTime", "11:00:00",
                "crossesMidnight", false,
                "breakPolicy", "NONE",
                "heartbeatEnabled", true,
                "heartbeatIntervalMinutes", 3
        ), 201);
        assertThat(tplNode.at("/data/shiftPattern").asText()).isEqualTo("SPLIT_SHIFT");
        assertThat(tplNode.at("/data/minRestMinutesBetweenShifts").asInt()).isEqualTo(480);
        String templateId = tplNode.at("/data/id").asText();

        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Instant shiftStart = now.minus(30, ChronoUnit.MINUTES);
        Instant shiftEnd = now.plus(3, ChronoUnit.HOURS);

        JsonNode rosterNode = postJson("/api/v1/shifts/roster/bulk", mgrToken, null, null, Map.of(
                "items", List.of(Map.of(
                        "userId", empUserId.toString(),
                        "branchId", branchA1,
                        "shiftTemplateId", templateId,
                        "scheduledStartAt", shiftStart.toString(),
                        "scheduledEndAt", shiftEnd.toString()
                ))
        ), 201);
        UUID shiftId = UUID.fromString(rosterNode.at("/data/0/id").asText());

        // Overlapping shift rejected with 409 SHIFT_OVERLAP
        mockMvc.perform(post("/api/v1/shifts/roster/bulk")
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of(
                                "items", List.of(Map.of(
                                        "userId", empUserId.toString(),
                                        "branchId", branchA1,
                                        "scheduledStartAt", shiftStart.plus(15, ChronoUnit.MINUTES).toString(),
                                        "scheduledEndAt", shiftEnd.plus(15, ChronoUnit.MINUTES).toString()
                                ))
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SHIFT_OVERLAP"));

        // 7. REAL M2<->M3: Signed Face Enrollment -> Signed Check-In -> Live Presence
        UUID enrollReqId = UUID.randomUUID();
        FaceEvidence enrollFace = signFace(tenantA, empUserId, deviceId, "ENROLL", enrollReqId, now, 1f, 0f, deviceKeyPair);
        postJson("/api/v1/biometrics/enroll", empToken, deviceId.toString(), enrollReqId.toString(),
                Map.of("face", enrollFace), 200);

        UUID checkInEventId = UUID.randomUUID();
        UUID clientSessionId = UUID.randomUUID();
        Instant checkInTs = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        FaceEvidence checkInFace = signFace(tenantA, empUserId, deviceId, "CHECK_IN", checkInEventId, checkInTs, 1f, 0f, deviceKeyPair);
        Map<String, Object> checkInBody = new LinkedHashMap<>();
        checkInBody.put("eventId", checkInEventId);
        checkInBody.put("clientSessionId", clientSessionId);
        checkInBody.put("branchId", UUID.fromString(branchA1));
        checkInBody.put("workShiftId", shiftId);
        checkInBody.put("clientTimestamp", checkInTs);
        checkInBody.put("face", checkInFace);
        checkInBody.put("location", Map.of("latitude", 10.8000, "longitude", 106.7000, "isMock", false));
        checkInBody.put("wifi", Map.of("bssid", "aa:11:22:33:44:55"));

        JsonNode checkInRes = postJson("/api/v1/attendance/check-in", empToken, deviceId.toString(), null, checkInBody, 200);
        assertThat(checkInRes.at("/data/status").asText()).isEqualTo("PRESENT");

        // Manager Live Presence reflects real M3 PRESENT session!
        MvcResult presenceRes = mockMvc.perform(get("/api/v1/manager/live-presence")
                        .header("Authorization", "Bearer " + mgrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.inShiftCount").value(1))
                .andExpect(jsonPath("$.data.items[0].fullName").value("Barista A1"))
                .andExpect(jsonPath("$.data.items[0].status").value("PRESENT"))
                .andReturn();
        assertThat(presenceRes.getResponse().getContentAsString()).contains("Barista A1");

        // 8. HR Request + Optimistic Locking 409 + Transactional M3 Face Re-enrollment Hook + Immutable Audit Logs
        JsonNode reenrollReq = postJson("/api/v1/requests", empToken, null, null, Map.of(
                "requestType", "FACE_REENROLLMENT",
                "summary", "Đăng ký lại khuôn mặt sau khi thay kính",
                "reason", "Độ nhận diện thay đổi"
        ), 201);
        String reqId = reenrollReq.at("/data/id").asText();

        // Approve with version 0 -> succeeds and unlocks M3 BiometricReenrollmentPort!
        postJson("/api/v1/approvals/" + reqId + "/decision", mgrToken, null, null, Map.of(
                "decision", "APPROVE", "expectedVersion", 0, "comment", "Đã xác nhận trực tiếp"
        ), 200);

        // Stale version 0 -> 409 VERSION_CONFLICT
        mockMvc.perform(post("/api/v1/approvals/" + reqId + "/decision")
                        .header("Authorization", "Bearer " + mgrToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of(
                                "decision", "APPROVE", "expectedVersion", 0, "comment", "Duplicate click"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));

        // Because M2 approval called M3 BiometricReenrollmentPort.approve in the same tx, re-enrollment now succeeds (revision 2)!
        UUID reenroll2Id = UUID.randomUUID();
        Instant ts2 = Instant.now().truncatedTo(ChronoUnit.MILLIS).plusMillis(5);
        FaceEvidence face2 = signFace(tenantA, empUserId, deviceId, "ENROLL", reenroll2Id, ts2, 0f, 1f, deviceKeyPair);
        postJson("/api/v1/biometrics/enroll", empToken, deviceId.toString(), reenroll2Id.toString(),
                Map.of("face", face2), 200);

        Long revision = jdbc.queryForObject(
                "SELECT revision FROM face_profiles WHERE tenant_id = ? AND user_id = ?",
                Long.class, tenantA, empUserId
        );
        assertThat(revision).isEqualTo(2L);

        // Owner reads immutable 6-field audit trail (BR-006)
        MvcResult auditRes = mockMvc.perform(get("/api/v1/audit-logs?limit=50")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andReturn();
        String auditBody = auditRes.getResponse().getContentAsString();
        assertThat(auditBody).contains("ORG_ONBOARDED");
        assertThat(auditBody).contains("HR_REQUEST_APPROVED");
        assertThat(auditBody).contains("FACE_ENROLLED");

        // 9. Verify GET /api/v1/users/me (MobileExtendedApi contract)
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + empToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value(empEmail));

        // 10. Verify End-to-End Shift Swap -> automatic PENDING approval -> Manager approves -> Shift reassigned & swap APPROVED
        JsonNode emp2Created = postJson("/api/v1/users", ownerToken, null, null, Map.of(
                "fullName", "Barista A2", "email", "emp2_" + suffix + "@e2e.vn", "password", "Secret@123",
                "role", "EMPLOYEE", "employmentType", "HOURLY_SHIFT", "defaultBranchId", branchA1
        ), 201);
        UUID emp2UserId = UUID.fromString(emp2Created.at("/data/id").asText());

        Instant futureStart = now.plus(2, ChronoUnit.DAYS);
        Instant futureEnd = futureStart.plus(4, ChronoUnit.HOURS);
        JsonNode futureRoster = postJson("/api/v1/shifts/roster/bulk", mgrToken, null, null, Map.of(
                "items", List.of(Map.of(
                        "userId", empUserId.toString(),
                        "branchId", branchA1,
                        "shiftTemplateId", templateId,
                        "scheduledStartAt", futureStart.toString(),
                        "scheduledEndAt", futureEnd.toString()
                ))
        ), 201);
        UUID swapShiftId = UUID.fromString(futureRoster.at("/data/0/id").asText());

        JsonNode swapRes = postJson("/api/v1/shifts/" + swapShiftId + "/swap-requests", empToken, null, null, Map.of(
                "targetColleagueId", emp2UserId.toString(),
                "reason", "Co lich thi cuoi ky"
        ), 201);
        UUID swapId = UUID.fromString(swapRes.at("/data/id").asText());

        MvcResult pendingRes = mockMvc.perform(get("/api/v1/approvals/pending")
                        .header("Authorization", "Bearer " + mgrToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode pendingItems = json.readTree(pendingRes.getResponse().getContentAsString()).path("data");
        String swapHrRequestId = null;
        for (JsonNode item : pendingItems) {
            if ("SHIFT_SWAP".equals(item.path("requestType").asText())) {
                swapHrRequestId = item.path("id").asText();
                break;
            }
        }
        assertThat(swapHrRequestId).isNotNull();

        postJson("/api/v1/approvals/" + swapHrRequestId + "/decision", mgrToken, null, null, Map.of(
                "decision", "APPROVE", "expectedVersion", 0, "comment", "Dong y doi ca"
        ), 200);

        UUID reassignedOwner = jdbc.queryForObject("SELECT user_id FROM work_shifts WHERE id = ?", UUID.class, swapShiftId);
        String swapStatus = jdbc.queryForObject("SELECT status FROM shift_swaps WHERE id = ?", String.class, swapId);
        assertThat(reassignedOwner).isEqualTo(emp2UserId);
        assertThat(swapStatus).isEqualTo("APPROVED");

        // 11. Database-level Integrity Gates (V7):
        // 11a. BR-006 Immutable audit_logs trigger rejects raw SQL UPDATE & DELETE
        assertThatThrownBy(() -> jdbc.update("UPDATE audit_logs SET result = 'FAILED' WHERE tenant_id = ?", tenantA))
                .hasMessageContaining("audit_logs is immutable");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_logs WHERE tenant_id = ?", tenantA))
                .hasMessageContaining("audit_logs is immutable");

        // 11b. BR-001 Partial unique index blocks second ACTIVE device for same (tenant_id, user_id)
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO user_devices(id, tenant_id, user_id, device_id, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                UUID.randomUUID(), tenantA, empUserId, UUID.randomUUID().toString()
        )).hasMessageContaining("uq_user_devices_one_active_per_user");

        // 11c. BR-003 Composite FK blocks cross-tenant branch reference in work_shifts
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO work_shifts(id, tenant_id, branch_id, user_id, scheduled_start_at, scheduled_end_at, status) "
                        + "VALUES (?, ?, ?, ?, NOW(), NOW() + interval '4 hours', 'SCHEDULED')",
                UUID.randomUUID(), tenantA, UUID.fromString(branchOfTenantB), empUserId
        )).hasMessageContaining("fk_work_shifts_branch_same_tenant");
    }

    private JsonNode postJson(
            String path, String bearerToken, String deviceId, String idempotencyKey, Object body, int expectedStatus
    ) throws Exception {
        var req = post(path).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        if (bearerToken != null) req.header("Authorization", "Bearer " + bearerToken);
        if (deviceId != null) req.header("X-Device-Id", deviceId);
        if (idempotencyKey != null) req.header("Idempotency-Key", idempotencyKey);
        MvcResult res = mockMvc.perform(req).andReturn();
        assertThat(res.getResponse().getStatus())
                .as("POST %s -> %s", path, res.getResponse().getContentAsString())
                .isEqualTo(expectedStatus);
        return json.readTree(res.getResponse().getContentAsString());
    }

    private JsonNode putJson(String path, String bearerToken, Object body, int expectedStatus) throws Exception {
        MvcResult res = mockMvc.perform(put(path)
                        .header("Authorization", "Bearer " + bearerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(body)))
                .andReturn();
        assertThat(res.getResponse().getStatus())
                .as("PUT %s -> %s", path, res.getResponse().getContentAsString())
                .isEqualTo(expectedStatus);
        return json.readTree(res.getResponse().getContentAsString());
    }

    private static KeyPair generateEcP256() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC");
        kpg.initialize(new ECGenParameterSpec("secp256r1"));
        return kpg.generateKeyPair();
    }

    private static FaceEvidence signFace(
            UUID tenant, UUID user, UUID device, String operation, UUID requestId,
            Instant captured, float x, float y, KeyPair signingKey
    ) throws Exception {
        UUID captureId = UUID.randomUUID();
        byte[] vector = ByteBuffer.allocate(8).putFloat(x).putFloat(y).array();
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(vector));
        String canonical = String.join("\n",
                "smartattendance-face-v1",
                tenant.toString(),
                user.toString(),
                device.toString(),
                operation,
                requestId.toString(),
                captureId.toString(),
                Long.toString(captured.toEpochMilli()),
                "fixture",
                "true",
                "0",
                hash
        );
        Signature sig = Signature.getInstance("SHA256withECDSA");
        sig.initSign(signingKey.getPrivate());
        sig.update(canonical.getBytes(StandardCharsets.UTF_8));
        return new FaceEvidence(
                captureId, captured, "fixture", List.of(x, y), true, 0,
                Base64.getUrlEncoder().withoutPadding().encodeToString(sig.sign())
        );
    }
}
