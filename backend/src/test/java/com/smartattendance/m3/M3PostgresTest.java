package com.smartattendance.m3;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartattendance.modules.attendance.contracts.AttendanceContextPort;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionPort;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionWorkflow;
import com.smartattendance.modules.attendance.internal.application.AttendanceService;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort;
import com.smartattendance.modules.biometrics.contracts.BiometricReenrollmentPort;
import com.smartattendance.modules.biometrics.contracts.FaceEvidence;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Principal;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=${M3_TEST_POSTGRES_URL}",
        "spring.datasource.username=${M3_TEST_POSTGRES_USER:postgres}",
        "spring.datasource.password=${M3_TEST_POSTGRES_PASSWORD:}",
        "app.biometrics.enabled=true", "app.biometrics.model=fixture", "app.biometrics.dimensions=2",
        "app.biometrics.key-id=test-fixture", "app.biometrics.keys=test-fixture:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration"
})
@AutoConfigureMockMvc(addFilters = false)
@EnabledIfEnvironmentVariable(named = "M3_TEST_POSTGRES_URL", matches = "jdbc:postgresql:.*")
class M3PostgresTest {
    @Autowired MockMvc api;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired BiometricReenrollmentPort reenrollment;
    @Autowired AttendanceCorrectionPort corrections;
    @Autowired AttendanceService attendance;
    @Autowired Platform platform;

    private UUID tenant, user, manager, branch, device, shift;
    private Instant now;
    private KeyPair signingKey;

    @BeforeEach
    void provisionRoster() throws Exception {
        tenant = UUID.randomUUID();
        user = UUID.randomUUID();
        manager = UUID.randomUUID();
        branch = UUID.randomUUID();
        device = UUID.randomUUID();
        shift = UUID.randomUUID();
        now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        signingKey = signingKey();
        jdbc.update("INSERT INTO organizations(id,name,org_type) VALUES (?, 'test', 'OFFICE')", tenant);
        jdbc.update("INSERT INTO branches(id,tenant_id,name,latitude,longitude,branch_type) VALUES (?,?,'branch',10.8,106.7,'OFFICE')",
                branch, tenant);
        insertUser(user, "EMPLOYEE");
        insertUser(manager, "MANAGER");
        setShift(now.minusSeconds(3600), now.plusSeconds(3600));
        platform.tenant = tenant;
        platform.user = user;
        platform.manager = manager;
        platform.branch = branch;
        platform.device = device;
        platform.key = (ECPublicKey) signingKey.getPublic();
        platform.review = false;
        platform.replaced = false;
        platform.failAudit = false;
        platform.queuedReviews = 0;
        platform.appliedCorrections = 0;
    }

    @Test
    void enrollmentRetriesReturnOneEncryptedProfileAndReplaceOnlyAfterApproved() throws Exception {
        UUID request = UUID.randomUUID();
        FaceEvidence signed = face("ENROLL", request, now, 1f, 0f, UUID.randomUUID());
        String first = send("/biometrics/enroll", request, Map.of("face", signed), 200);
        String retry = send("/biometrics/enroll", request, Map.of("face", signed), 200);
        assertThat(json.readTree(first).path("data")).isEqualTo(json.readTree(retry).path("data"));
        assertThat(count("face_profiles")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT encrypted_embedding FROM face_profiles WHERE tenant_id=?", byte[].class, tenant))
                .hasSize(36);
        enroll(0f, 1f, 409);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> reenrollment.approve(tenant, user, UUID.randomUUID(), UUID.randomUUID())))
                .hasMessage("FORBIDDEN");
        tx.executeWithoutResult(status -> reenrollment.approve(tenant, user, manager, UUID.randomUUID()));
        platform.failAudit = true;
        enroll(0f, 1f, 503);
        assertThat(jdbc.queryForObject("SELECT revision FROM face_profiles WHERE tenant_id=?", Long.class, tenant)).isEqualTo(1L);
        platform.failAudit = false;
        enroll(0f, 1f, 200);
        assertThat(jdbc.queryForObject("SELECT revision FROM face_profiles WHERE tenant_id=?", Long.class, tenant)).isEqualTo(2L);
        assertThat(count("audit_logs")).isEqualTo(3);
    }

    @Test
    void tc001ChecksDeviceUserAndOriginalBranchAndRejectsReusedCapture() throws Exception {
        enroll(1f, 0f, 200);
        UUID client = UUID.randomUUID();
        assertCode(send("/attendance/check-in", null, action("CHECK_IN", client, branch, now, 0f, 1f), 422), "FACE_NOT_MATCHED");
        Map<String, Object> checkIn = action("CHECK_IN", client, branch, now, 1f, 0f);
        api.perform(post("/api/v1/attendance/check-in").principal(() -> "other-tenant")
                        .header("X-Device-Id", device).contentType("application/json").content(json.writeValueAsBytes(checkIn)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("DEVICE_MISMATCH"));
        send("/attendance/check-in", null, checkIn, 200);
        assertCode(send("/attendance/check-out", null,
                action("CHECK_OUT", client, UUID.randomUUID(), now.plusSeconds(1), 1f, 0f), 403), "BRANCH_MISMATCH");
        Map<String, Object> copied = action("CHECK_OUT", client, branch, now.plusSeconds(1), 1f, 0f);
        UUID oldCapture = ((FaceEvidence) checkIn.get("face")).captureId();
        copied.put("face", face("CHECK_OUT", (UUID) copied.get("eventId"), now.plusSeconds(1), 1f, 0f, oldCapture));
        assertCode(send("/attendance/check-out", null, copied, 409), "CAPTURE_ALREADY_USED");
        platform.device = UUID.randomUUID();
        platform.key = (ECPublicKey) (signingKey = signingKey()).getPublic();
        device = platform.device;
        api.perform(get("/api/v1/attendance/active-session").principal(() -> "employee").header("X-Device-Id", device))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.clientSessionId").value(client.toString()));
        send("/attendance/check-out", null, action("CHECK_OUT", client, branch, now.plusSeconds(1), 1f, 0f), 200);
        assertThat(count("attendance_events")).isEqualTo(2);
    }

    @Test
    void repairsLateCheckoutAndKeepsAcceptedResultAfterExpiry() throws Exception {
        Instant end = now.minusSeconds(60);
        setShift(end.minusSeconds(3600), end);
        enroll(1f, 0f, 200);
        UUID client = UUID.randomUUID();
        send("/attendance/check-in", null, action("CHECK_IN", client, branch, end.minusSeconds(3600), 1f, 0f), 200);
        Map<String, Object> checkout = action("CHECK_OUT", client, branch, end, 1f, 0f);
        assertThat(data(send("/attendance/check-out", null, checkout, 200)).path("status").asText()).isEqualTo("CHECKED_OUT");
        assertThat(jdbc.queryForObject("SELECT check_out_at FROM attendance_sessions WHERE tenant_id=?", Timestamp.class, tenant).toInstant())
                .isEqualTo(end);
        jdbc.update("UPDATE attendance_sessions SET scheduled_start_at=?,scheduled_end_at=? WHERE tenant_id=?",
                Timestamp.from(now.minusSeconds(91_000)), Timestamp.from(now.minusSeconds(87_000)), tenant);
        assertThat(data(send("/attendance/check-out", null, checkout, 200)).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(count("attendance_events")).isEqualTo(2);
    }

    @Test
    void lateCheckoutQueuesReviewWithoutAlteringWorkTimes() throws Exception {
        Instant end = now.minusSeconds(10);
        setShift(end.minusSeconds(3600), end);
        enroll(1f, 0f, 200);
        UUID client = UUID.randomUUID();
        send("/attendance/check-in", null, action("CHECK_IN", client, branch, end.minusSeconds(3600), 1f, 0f), 200);
        platform.review = true;
        Map<String, Object> checkout = action("CHECK_OUT", client, branch, end, 1f, 0f);
        JsonNode review = data(send("/attendance/check-out", null, checkout, 200));
        assertThat(review.path("outcome").asText()).isEqualTo("PENDING_REVIEW");
        assertThat(review.path("status").asText()).isEqualTo("PENDING_CORRECTION");
        assertThat(jdbc.queryForObject("SELECT check_out_at FROM attendance_sessions WHERE tenant_id=?", Timestamp.class, tenant)).isNull();
        send("/attendance/check-out", null, checkout, 200);
        assertThat(platform.queuedReviews).isEqualTo(1);
    }

    @Test
    void expiresNewCheckInAfterTheDeadlineAndRejectsBadSignature() throws Exception {
        Instant end = now.minusSeconds(86_401);
        setShift(end.minusSeconds(3600), end);
        enroll(1f, 0f, 200);
        assertCode(send("/attendance/check-in", null,
                action("CHECK_IN", UUID.randomUUID(), branch, end, 1f, 0f), 422), "OFFLINE_SYNC_EXPIRED");
        setShift(now.minusSeconds(60), now.plusSeconds(3600));
        var checkIn = action("CHECK_IN", UUID.randomUUID(), branch, now, 1f, 0f);
        FaceEvidence proof = (FaceEvidence) checkIn.get("face");
        checkIn.put("face", new FaceEvidence(proof.captureId(), proof.capturedAt(), proof.modelVersion(),
                List.of(0f, 1f), proof.livenessPassed(), proof.maxAbsPoseDegrees(), proof.signature()));
        assertCode(send("/attendance/check-in", null, checkIn, 422), "INVALID_FACE_EVIDENCE");
        assertThat(count("attendance_events")).isZero();
    }

    @Test
    void checkoutDeductsFixedBreakFromWorkedMinutes() throws Exception {
        Instant start = now.minusSeconds(3600);
        Instant end = now.plusSeconds(600);
        enroll(1f, 0f, 200);
        platform.shift = new AttendanceContextPort.Shift(shift, branch, start, end, "FIXED_WINDOW",
                start.plusSeconds(900), start.plusSeconds(2700), true, false);
        UUID client = UUID.randomUUID();
        send("/attendance/check-in", null, action("CHECK_IN", client, branch, start, 1f, 0f), 200);
        send("/attendance/check-out", null, action("CHECK_OUT", client, branch, now, 1f, 0f), 200);
        assertThat(jdbc.queryForObject("SELECT worked_minutes FROM attendance_sessions WHERE tenant_id=?", Integer.class, tenant))
                .isEqualTo(30);
    }

    @Test
    void queuesEarlierOfflineBreakEventsWithoutReopeningAutoClosedShift() throws Exception {
        Instant end = now.minusSeconds(600);
        Instant start = end.minusSeconds(3600);
        setShift(start, end);
        platform.shift = new AttendanceContextPort.Shift(shift, branch, start, end, "FLEXIBLE_DURATION", null, null, true, false);
        enroll(1f, 0f, 200);
        UUID client = UUID.randomUUID();
        send("/attendance/check-in", null, action("CHECK_IN", client, branch, start, 1f, 0f), 200);
        assertThat(data(send("/attendance/break/start", null, Map.of("eventId", UUID.randomUUID(),
                "clientSessionId", client, "clientTimestamp", start.plusSeconds(1200)), 200)).path("status").asText())
                .isEqualTo("PENDING_CORRECTION");
        send("/attendance/break/end", null, Map.of("eventId", UUID.randomUUID(), "clientSessionId", client,
                "clientTimestamp", start.plusSeconds(1800)), 200);
        send("/attendance/check-out", null, action("CHECK_OUT", client, branch, end, 1f, 0f), 200);
        assertThat(jdbc.queryForObject("SELECT worked_minutes FROM attendance_sessions WHERE tenant_id=?", Integer.class, tenant))
                .isEqualTo(50);
    }

    @Test
    void checksOutLegacySessionUsingItsStoredBranchAndAssignedShift() throws Exception {
        enroll(1f, 0f, 200);
        UUID client = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO attendance_sessions(id,tenant_id,user_id,branch_id,work_shift_id,client_session_id,check_in_at,status)
                VALUES (?,?,?,?,?,?,?,'PRESENT')
                """, UUID.randomUUID(), tenant, user, branch, shift, client, Timestamp.from(now.minusSeconds(600)));
        send("/attendance/check-out", null, action("CHECK_OUT", client, branch, now, 1f, 0f), 200);
        assertThat(jdbc.queryForObject("SELECT scheduled_end_at FROM attendance_sessions WHERE tenant_id=?", Timestamp.class, tenant)
                .toInstant()).isEqualTo(platform.shift.endsAt());
    }

    @Test
    void scheduledAutoCloseUpdatesAnOpenSessionWithAudit() throws Exception {
        enroll(1f, 0f, 200);
        UUID client = UUID.randomUUID();
        send("/attendance/check-in", null, action("CHECK_IN", client, branch, now, 1f, 0f), 200);
        jdbc.update("UPDATE attendance_sessions SET scheduled_end_at=? WHERE tenant_id=?", Timestamp.from(now), tenant);
        attendance.autoClose(tenant);
        attendance.autoClose(tenant);
        assertThat(jdbc.queryForObject("SELECT status FROM attendance_sessions WHERE tenant_id=?", String.class, tenant))
                .isEqualTo("PENDING_CORRECTION");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE tenant_id=? AND action='ATTENDANCE_AUTO_CLOSED'",
                Integer.class, tenant)).isEqualTo(1);
    }

    @Test
    void fr005AcceptsPhotoFreeCorrectionAndAppliesOnlyAfterApproval() throws Exception {
        Instant end = now.minusSeconds(90_000);
        setShift(end.minusSeconds(3600), end);
        UUID request = UUID.randomUUID();
        Map<String, Object> form = Map.of("workShiftId", shift, "reason", "Sự kiện đã hết hạn",
                "requestedCheckOut", end, "kind", "EXPIRED_OFFLINE_SYNC");
        UUID correctionId = UUID.fromString(data(send("/attendance/corrections", request, form, 200))
                .path("correctionId").asText());
        assertThat(count("attendance_sessions")).isZero();
        assertThat(platform.appliedCorrections).isZero();
        tx.executeWithoutResult(status -> corrections.decide(tenant, correctionId, manager, 0, true));
        assertThat(platform.appliedCorrections).isEqualTo(1);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> corrections.decide(tenant, correctionId, manager, 0, true)))
                .hasMessage("CORRECTION_VERSION_CONFLICT");
        assertThat(count("attendance_corrections")).isEqualTo(1);
    }

    @Test
    void concurrentEnrollmentHasExactlyOneWinner() throws Exception {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        FaceEvidence firstCapture = face("ENROLL", first, now, 1f, 0f, UUID.randomUUID());
        FaceEvidence secondCapture = face("ENROLL", second, now, 1f, 0f, UUID.randomUUID());
        var pool = Executors.newFixedThreadPool(2);
        try {
            var resultA = pool.submit(() -> call("/biometrics/enroll", first, Map.of("face", firstCapture)).getResponse().getStatus());
            var resultB = pool.submit(() -> call("/biometrics/enroll", second, Map.of("face", secondCapture)).getResponse().getStatus());
            assertThat(List.of(resultA.get(), resultB.get())).containsExactlyInAnyOrder(200, 409);
            assertThat(count("face_profiles")).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private void enroll(float x, float y, int status) throws Exception {
        UUID request = UUID.randomUUID();
        send("/biometrics/enroll", request, Map.of("face", face("ENROLL", request,
                Instant.now().truncatedTo(ChronoUnit.MILLIS).plusMillis(1), x, y, UUID.randomUUID())), status);
    }

    private Map<String, Object> action(String operation, UUID client, UUID actionBranch, Instant captured, float x, float y) throws Exception {
        UUID id = UUID.randomUUID();
        return new HashMap<>(Map.of("eventId", id, "clientSessionId", client, "branchId", actionBranch,
                "workShiftId", shift, "clientTimestamp", captured, "face", face(operation, id, captured, x, y, UUID.randomUUID()),
                "location", Map.of("latitude", 10.8, "longitude", 106.7, "isMock", false),
                "wifi", Map.of("bssid", "aa:11:22:33:44:55")));
    }

    private FaceEvidence face(String operation, UUID request, Instant captured, float x, float y, UUID capture) throws Exception {
        byte[] vector = ByteBuffer.allocate(8).putFloat(x).putFloat(y).array();
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(vector));
        String body = String.join("\n", "smartattendance-face-v1", tenant.toString(), user.toString(), device.toString(),
                operation, request.toString(), capture.toString(), Long.toString(captured.toEpochMilli()), "fixture", "true", "0", hash);
        Signature signature = Signature.getInstance("SHA256withECDSA");
        signature.initSign(signingKey.getPrivate());
        signature.update(body.getBytes(StandardCharsets.UTF_8));
        return new FaceEvidence(capture, captured, "fixture", List.of(x, y), true, 0,
                Base64.getUrlEncoder().withoutPadding().encodeToString(signature.sign()));
    }

    private static KeyPair signingKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }

    private void insertUser(UUID id, String role) {
        jdbc.update("""
                INSERT INTO users(id,tenant_id,default_branch_id,employee_code,full_name,email,password_hash,role,employment_type)
                VALUES (?,?,?,?,'fixture',?,'fixture',?,'MONTHLY_FIXED')
                """, id, tenant, branch, id.toString(), id + "@example.test", role);
    }

    private void setShift(Instant start, Instant end) {
        jdbc.update("""
                INSERT INTO work_shifts(id,tenant_id,branch_id,user_id,scheduled_start_at,scheduled_end_at,status)
                VALUES (?,?,?,?,?,?,'SCHEDULED') ON CONFLICT(id) DO UPDATE SET
                    scheduled_start_at=excluded.scheduled_start_at,scheduled_end_at=excluded.scheduled_end_at
                """, shift, tenant, branch, user, Timestamp.from(start), Timestamp.from(end));
        platform.shift = new AttendanceContextPort.Shift(shift, branch, start, end, "NONE", null, null, true, false);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE tenant_id = ?", Integer.class, tenant);
    }

    private org.springframework.test.web.servlet.MvcResult call(String path, UUID key, Object data) throws Exception {
        var request = post("/api/v1" + path).principal(() -> "employee").header("X-Device-Id", device)
                .contentType("application/json").content(json.writeValueAsBytes(data));
        if (key != null) request.header("Idempotency-Key", key);
        return api.perform(request).andReturn();
    }

    private String send(String path, UUID key, Object data, int expectedStatus) throws Exception {
        var response = call(path, key, data).getResponse();
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(expectedStatus);
        return response.getContentAsString();
    }

    private JsonNode data(String response) throws Exception {
        return json.readTree(response).path("data");
    }

    private void assertCode(String response, String code) throws Exception {
        assertThat(json.readTree(response).path("error").path("code").asText()).isEqualTo(code);
    }

    @TestConfiguration
    static class IntegrationPorts {
        @Bean
        Platform platform(JdbcTemplate jdbc, ObjectMapper json) {
            return new Platform(jdbc, json);
        }
    }

    static class Platform implements BiometricPlatformPort, AttendanceContextPort, AttendanceCorrectionWorkflow {
        UUID tenant, user, manager, branch, device;
        Shift shift;
        ECPublicKey key;
        boolean review, replaced, failAudit;
        int queuedReviews, appliedCorrections;
        private final JdbcTemplate jdbc;
        private final ObjectMapper json;

        Platform(JdbcTemplate jdbc, ObjectMapper json) {
            this.jdbc = jdbc;
            this.json = json;
        }

        @Override public Optional<Actor> authenticatedActor(Principal principal) {
            return Optional.of("employee".equals(principal.getName()) ? new Actor(tenant, user)
                    : new Actor(UUID.randomUUID(), UUID.randomUUID()));
        }

        @Override public Optional<ECPublicKey> activeDeviceKey(UUID tenantId, UUID userId, UUID deviceId) {
            return tenant.equals(tenantId) && user.equals(userId) && device.equals(deviceId)
                    ? Optional.of(key) : Optional.empty();
        }

        @Override public boolean canApproveReenrollment(UUID tenantId, UUID approverId, UUID userId) {
            return tenant.equals(tenantId) && manager.equals(approverId) && user.equals(userId);
        }

        @Override public void appendAudit(UUID tenantId, AuditEntry entry) {
            if (failAudit) throw new IllegalStateException("fixture audit failure");
            jdbc.update("""
                    INSERT INTO audit_logs(id,tenant_id,actor_id,action,resource_type,resource_id,created_at,result,context_json)
                    VALUES (?,?,?,?,'TEST_RESOURCE',?,?,?,?::jsonb)
                    """, UUID.randomUUID(), tenantId, entry.actor(), entry.action(), entry.resource().toString(),
                    Timestamp.from(entry.timestamp()), entry.result(), json.valueToTree(entry.context()).toString());
        }

        @Override public Optional<Shift> assignedShift(UUID tenantId, UUID userId, UUID id) {
            return tenant.equals(tenantId) && user.equals(userId) && shift.id().equals(id)
                    ? Optional.of(shift) : Optional.empty();
        }

        @Override public Optional<Branch> branch(UUID tenantId, UUID id) {
            return tenant.equals(tenantId) && branch.equals(id)
                    ? Optional.of(new Branch(10.8, 106.7, 200, Set.of("aa:11:22:33:44:55"))) : Optional.empty();
        }

        @Override public boolean checkoutRequiresReview(UUID tenant, UUID user, UUID shift, UUID session) { return review; }
        @Override public void enqueueLateCheckoutReview(UUID tenant, UUID user, UUID branch, UUID session, UUID event, Instant when) { queuedReviews++; }
        @Override public List<UUID> tenantsForAutoClose() { return List.of(); }
        @Override public UUID systemActor(UUID tenant) { return manager; }
        @Override public boolean previousDeviceWasReplaced(UUID tenant, UUID user, UUID currentDevice) { return replaced; }
        @Override public boolean ownsEvidence(UUID tenant, UUID user, UUID evidenceId) { return false; }
        @Override public void enqueue(Adjustment adjustment) {}
        @Override public boolean mayDecide(UUID tenantId, UUID approver, UUID givenBranch) {
            return tenant.equals(tenantId) && manager.equals(approver) && branch.equals(givenBranch);
        }
        @Override public void applyApprovedAdjustment(Adjustment adjustment) { appliedCorrections++; }
    }
}
