package com.smartattendance.m3;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smartattendance.modules.attendance.contracts.AttendanceContextPort;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionPort;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionWorkflow;
import com.smartattendance.modules.attendance.internal.application.AttendanceService;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort;
import com.smartattendance.modules.biometrics.contracts.BiometricReenrollmentPort;
import com.smartattendance.modules.biometrics.contracts.BiometricVerificationPort;
import com.smartattendance.modules.biometrics.contracts.FaceEvidence;
import com.smartattendance.modules.payroll.contracts.PayrollAccess;
import com.smartattendance.modules.payroll.contracts.PayrollContextPort;
import com.smartattendance.modules.payroll.contracts.PayrollQueryPort;
import com.smartattendance.modules.payroll.internal.application.Commands;
import com.smartattendance.modules.payroll.internal.application.PayrollRunService;
import com.smartattendance.modules.payroll.internal.infrastructure.PayrollStore;
import com.smartattendance.modules.payroll.internal.infrastructure.Vault;
import com.smartattendance.modules.attendance.contracts.AttendancePayrollPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.KeyPair;
import java.security.Principal;
import java.security.interfaces.ECPublicKey;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;

import static com.smartattendance.m3.SignedFaceFixture.signingKey;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "app.biometrics.enabled=true",
        "app.biometrics.key-id=test-fixture", "app.biometrics.keys=test-fixture:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration"
})
@AutoConfigureMockMvc(addFilters = false)
@EnabledIf("com.smartattendance.m3.M3TestDatabase#enabled")
class M3PostgresTest {
    private static final String MODEL = "sface-2021dec-mlkit5-v1";
    private static final int DIMENSIONS = 128;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", M3TestDatabase::url);
        properties.add("spring.datasource.username", M3TestDatabase::user);
        properties.add("spring.datasource.password", M3TestDatabase::password);
    }

    @Autowired MockMvc api;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired BiometricReenrollmentPort reenrollment;
    @Autowired BiometricVerificationPort verification;
    @Autowired AttendanceCorrectionPort corrections;
    @Autowired AttendanceService attendance;
    @Autowired AttendancePayrollPort payrollAttendance;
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
        platform.lockLookup = null;
        platform.forwarded = 0;
        platform.replaced = false;
        platform.failAudit = false;
        platform.storageUnavailable = false;
        platform.employees.clear();
        platform.queuedReviews = 0;
        platform.appliedCorrections = 0;
        platform.visibleAt = null;
        platform.photo = UUID.randomUUID();
        platform.document = UUID.randomUUID();
    }

    // BR-001: Jackson must reject malformed JSON before checking a signature over coerced values.
    @ParameterizedTest
    @CsvSource({
            "maxAbsPoseDegrees, 30.5", "maxAbsPoseDegrees, 0.0", "maxAbsPoseDegrees, '\"0\"'",
            "livenessPassed, '\"true\"'", "livenessPassed, 1"
    })
    void rejectCoercedFaceFields(String field, String literal) throws Exception {
        UUID key = UUID.randomUUID();
        int pose = literal.equals("30.5") ? 30 : 0;
        var proof = signedFace("ENROLL", key, now, UUID.randomUUID(), MODEL, vector(1, 0), pose);
        ObjectNode faceJson = json.valueToTree(proof);
        faceJson.set(field, json.readTree(literal));
        assertCode(send("/biometrics/enroll", key, Map.of("face", faceJson), 400), "INVALID_REQUEST");
        assertThat(count("face_profiles")).isZero();
        assertThat(count("biometric_captures")).isZero();
        assertThat(count("audit_logs")).isZero();

        enroll(1, 0, 200);
        var checkIn = action("CHECK_IN", UUID.randomUUID(), branch, now, 1, 0);
        faceJson = json.valueToTree(signedFace("CHECK_IN", (UUID) checkIn.get("eventId"), now,
                UUID.randomUUID(), MODEL, vector(1, 0), pose));
        faceJson.set(field, json.readTree(literal));
        checkIn.put("face", faceJson);
        assertCode(send("/attendance/check-in", null, checkIn, 400), "INVALID_REQUEST");
        assertThat(count("attendance_sessions")).isZero();
        assertThat(count("biometric_captures")).isOne();
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 30, 31})
    void integerPoseStillUsesDomainLimits(int pose) throws Exception {
        UUID key = UUID.randomUUID();
        var proof = signedFace("ENROLL", key, now, UUID.randomUUID(), MODEL, vector(1, 0), pose);
        boolean valid = pose >= 0 && pose <= 30;
        String response = send("/biometrics/enroll", key, Map.of("face", proof), valid ? 200 : 422);
        if (!valid) assertCode(response, "INVALID_FACE_EVIDENCE");
        assertThat(count("face_profiles")).isEqualTo(valid ? 1 : 0);
    }

    @Test
    void offlineEarlyCheckInUsesCaptureTimeAndKeepsTheOriginalReceipt() throws Exception {
        // Enroll before capture. Submit both events later, after the shift has started.
        now = now.minusSeconds(2400);
        enroll(1, 0, 200);
        Instant start = now.plusSeconds(1800);
        setShift(start, start.plusSeconds(3600));
        UUID client = UUID.randomUUID();
        var tooEarly = action("CHECK_IN", client, branch, start.minusSeconds(901), 1, 0);
        assertCode(send("/attendance/check-in", null, tooEarly, 422), "CHECK_IN_TOO_EARLY");
        assertThat(count("attendance_sessions")).isZero();
        var earliest = start.minusSeconds(900);
        var allowed = action("CHECK_IN", client, branch, earliest, 1, 0);
        send("/attendance/check-in", null, allowed, 200);
        send("/attendance/check-in", null, allowed, 200);
        var checkout = action("CHECK_OUT", client, branch, start.plusSeconds(300), 1, 0);
        send("/attendance/check-out", null, checkout, 200);
        var row = jdbc.queryForMap("SELECT check_in_at,worked_minutes FROM attendance_sessions WHERE tenant_id=?", tenant);
        assertThat(((Timestamp) row.get("check_in_at")).toInstant()).isEqualTo(earliest);
        assertThat(row.get("worked_minutes")).isEqualTo(5);
        assertThat(count("attendance_events")).isEqualTo(2);
    }

    @Test
    void signed128DimensionalCheckInUsesCosineThresholdAndLastCoordinate() throws Exception {
        enroll(1, 0, 200);
        UUID client = UUID.randomUUID();
        var below = action("CHECK_IN", client, branch, now, 0.849f, 0.528392f);
        assertCode(send("/attendance/check-in", null, below, 422), "FACE_NOT_MATCHED");
        assertThat(count("attendance_sessions")).isZero();
        var accepted = action("CHECK_IN", client, branch, now, 0.85f, 0.5267827f);
        send("/attendance/check-in", null, accepted, 200);
        Instant captured = now;
        for (String op : List.of("TEMP_OUT", "TEMP_IN", "CHECK_OUT")) {
            captured = captured.plusSeconds(1);
            var event = action(op, client, branch, captured, 1, 0);
            if (op.equals("TEMP_OUT")) event.put("reason", "fixture");
            send("/attendance/" + op.toLowerCase(java.util.Locale.ROOT).replace('_', '-'), null, event, 200);
        }
        assertThat(count("biometric_captures")).isEqualTo(5);
    }

    @Test
    void temporaryScansBindReasonBranchAndFreshEvidenceToSameSession() throws Exception {
        enroll(1f, 0f, 200);
        UUID client = UUID.randomUUID();
        send("/attendance/check-in", null, action("CHECK_IN", client, branch, now, 1f, 0f), 200);
        var out = action("TEMP_OUT", client, branch, now.plusSeconds(1), 1f, 0f);
        out.keySet().removeAll(List.of("branchId", "workShiftId", "location", "wifi"));
        out.put("reason", "  ");
        assertCode(send("/attendance/temp-out", null, out, 400), "INVALID_REQUEST");
        out.put("reason", "Delivery");
        var departure = data(send("/attendance/temp-out", null, out, 200));
        assertThat(departure.path("status").asText()).isEqualTo("TEMPORARILY_AWAY");
        assertThat(departure.path("clientSessionId").asText()).isEqualTo(client.toString());
        assertThat(data(send("/attendance/temp-out", null, out, 200)).path("idempotentReplay").asBoolean()).isTrue();

        var time = now.plusSeconds(2);
        String path = "/attendance/temp-in";
        assertCode(send(path, null, action("TEMP_IN", client, UUID.randomUUID(), time, 1f, 0f), 403),
                "BRANCH_MISMATCH");
        var back = action("TEMP_IN", client, branch, time, 1f, 0f);
        back.keySet().removeAll(List.of("branchId", "workShiftId"));
        Object wifi = back.put("wifi", Map.of("bssid", "aa:11:22:33:44:66"));
        assertCode(send(path, null, back, 422), "UNAPPROVED_WIFI_BSSID");
        back.put("wifi", wifi);
        Object gps = back.put("location", Map.of("latitude", 10.8, "longitude", 106.7, "isMock", true));
        assertCode(send(path, null, back, 422), "MOCK_LOCATION_REJECTED");
        back.put("location", Map.of("latitude", 12.0, "longitude", 106.7, "isMock", false));
        assertCode(send(path, null, back, 422), "OUTSIDE_GEOFENCE");
        back.put("location", gps);
        var used = ((FaceEvidence) out.get("face")).captureId();
        Object fresh = back.put("face", face("TEMP_IN", (UUID) back.get("eventId"), time, 1f, 0f, used));
        assertCode(send(path, null, back, 409), "CAPTURE_ALREADY_USED");
        back.put("face", fresh);
        var receipt = data(send(path, null, back, 200));
        assertThat(receipt.path("status").asText()).isEqualTo("PRESENT");
        assertThat(receipt.path("sessionId")).isEqualTo(departure.path("sessionId"));
        assertThat(count("attendance_events")).isEqualTo(3);
    }

    @Test
    void replacementDeviceKeepsProfileAndOldDeviceLosesAccess() throws Exception {
        UUID key = UUID.randomUUID();
        var body = Map.of("face", face("ENROLL", key, now, 1, 0, UUID.randomUUID()));
        var profileId = data(send("/biometrics/enroll", key, body, 200)).get("faceProfileId").asText();
        var oldAction = action("CHECK_IN", UUID.randomUUID(), branch, now, 1, 0);
        platform.device = UUID.randomUUID();
        signingKey = signingKey();
        platform.key = (ECPublicKey) signingKey.getPublic();
        api.perform(get("/api/v1/biometrics/status").principal(() -> "employee").header("X-Device-Id", device))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("DEVICE_MISMATCH"));
        assertCode(send("/biometrics/enroll", key, body, 403), "DEVICE_MISMATCH");
        assertCode(send("/attendance/check-in", null, oldAction, 403), "DEVICE_MISMATCH");
        device = platform.device;
        api.perform(get("/api/v1/biometrics/status").principal(() -> "employee").header("X-Device-Id", device))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.faceProfileId").value(profileId))
                .andExpect(jsonPath("$.data.status").value("ENROLLED"));
        assertCode(send("/attendance/check-in", null, oldAction, 422), "INVALID_FACE_EVIDENCE");
        send("/attendance/check-in", null, action("CHECK_IN", UUID.randomUUID(), branch, now, 1, 0), 200);
        assertThat(count("face_profiles")).isOne();
        assertThat(count("biometric_captures")).isEqualTo(2);
    }

    @Test
    void sameUserAndDeviceInAnotherTenantCannotSeeOrReplayProfile() throws Exception {
        UUID key = UUID.randomUUID();
        var body = Map.of("face", face("ENROLL", key, now, 1, 0, UUID.randomUUID()));
        send("/biometrics/enroll", key, body, 200);
        // Change just the authenticated tenant to exercise the tenant predicate independently.
        platform.tenant = UUID.randomUUID();
        api.perform(get("/api/v1/biometrics/status").principal(() -> "employee").header("X-Device-Id", device))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("NOT_ENROLLED"))
                .andExpect(jsonPath("$.data.faceProfileId").doesNotExist());
        assertCode(send("/biometrics/enroll", key, body, 422), "INVALID_FACE_EVIDENCE");
        assertThat(count("biometric_captures")).isOne();
    }

    @Test
    void delayedCaptureRequiresCurrentModelAndCurrentProfile() throws Exception {
        enroll(1, 0, 200);
        var delayed = action("CHECK_IN", UUID.randomUUID(), branch, now, 1, 0);
        jdbc.update("UPDATE face_profiles SET model_version='retired' WHERE tenant_id=?", tenant);
        assertCode(send("/attendance/check-in", null, delayed, 422), "FACE_MODEL_MISMATCH");
        tx.executeWithoutResult(s -> reenrollment.approve(tenant, user, manager, UUID.randomUUID()));
        enroll(0, 1, 200);
        assertCode(send("/attendance/check-in", null, delayed, 422), "FACE_NOT_MATCHED");
        assertThat(count("attendance_sessions")).isZero();
        assertThat(count("biometric_captures")).isEqualTo(2);
    }

    @Test
    @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void unavailableKeyFailsClosedWithoutLeakingEvidence(org.springframework.boot.test.system.CapturedOutput logs)
            throws Exception {
        enroll(1, 0, 200);
        var checkIn = action("CHECK_IN", UUID.randomUUID(), branch, now, 0.9876543f, 0.1234567f);
        var face = (FaceEvidence) checkIn.get("face");
        jdbc.update("UPDATE face_profiles SET encryption_key_id='unavailable' WHERE tenant_id=?", tenant);
        String response = send("/attendance/check-in", null, checkIn, 503);
        assertThat(count("attendance_sessions")).isZero();
        assertThat(count("biometric_captures")).isOne();
        assertThat(logs.getAll()).contains("M3 operation failed");
        assertThat(logs.getAll() + response).doesNotContain(face.signature(), "0.9876543", "0.1234567",
                "encrypted_embedding", "Face profile encryption unavailable");
        jdbc.update("UPDATE face_profiles SET encryption_key_id='test-fixture' WHERE tenant_id=?", tenant);
        send("/attendance/check-in", null, checkIn, 200);
    }

    @Test
    void storageFailureDuringEnrollmentRollsBackAndAllowsIdenticalRetry() throws Exception {
        UUID key = UUID.randomUUID();
        var body = Map.of("face", face("ENROLL", key, now, 1, 0, UUID.randomUUID()));
        platform.storageUnavailable = true;
        send("/biometrics/enroll", key, body, 503);
        assertThat(count("face_profiles")).isZero();
        assertThat(count("biometric_captures")).isZero();
        assertThat(count("audit_logs")).isZero();
        platform.storageUnavailable = false;
        send("/biometrics/enroll", key, body, 200);
        assertThat(count("face_profiles")).isOne();
        assertThat(count("biometric_captures")).isOne();
    }

    @Test
    void simultaneousEmployeesVerifyAgainstTheirOwnProfiles() throws Exception {
        int workers = 8;
        var attempts = new java.util.ArrayList<BiometricVerificationPort.Attempt>();
        for (int i = 0; i < workers; i++) {
            user = platform.user = UUID.randomUUID();
            device = platform.device = UUID.randomUUID();
            signingKey = signingKey();
            platform.key = (ECPublicKey) signingKey.getPublic();
            platform.employees.put(user, new Platform.Binding(device, platform.key));
            insertUser(user, "EMPLOYEE");
            var sample = vector(0, 0);
            sample.set(i, 1f);
            UUID key = UUID.randomUUID();
            send("/biometrics/enroll", key, Map.of("face",
                    signedFace("ENROLL", key, now, UUID.randomUUID(), MODEL, sample)), 200);
            UUID event = UUID.randomUUID();
            attempts.add(new BiometricVerificationPort.Attempt(tenant, user, device,
                    BiometricVerificationPort.Operation.CHECK_IN, event, now,
                    signedFace("CHECK_IN", event, now, UUID.randomUUID(), MODEL, sample)));
        }
        var pool = Executors.newFixedThreadPool(workers);
        var gate = new java.util.concurrent.CyclicBarrier(workers);
        var threads = java.lang.management.ManagementFactory.getThreadMXBean();
        // Optional diagnostics only. Never gate correctness on machine-specific timing.
        var metrics = threads instanceof com.sun.management.ThreadMXBean bean
                && bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled()
                && bean.isCurrentThreadCpuTimeSupported() && bean.isThreadCpuTimeEnabled() ? bean : null;
        record Measurement(long elapsedMs, long cpuNanos, long allocatedBytes) {}
        try {
            var results = attempts.stream().map(attempt -> pool.submit(() -> {
                gate.await(10, java.util.concurrent.TimeUnit.SECONDS);
                long bytes = metrics == null ? 0 : metrics.getCurrentThreadAllocatedBytes();
                long cpu = metrics == null ? 0 : metrics.getCurrentThreadCpuTime();
                long start = System.nanoTime();
                tx.executeWithoutResult(s -> verification.verify(attempt));
                return new Measurement((System.nanoTime() - start) / 1_000_000,
                        metrics == null ? 0 : metrics.getCurrentThreadCpuTime() - cpu,
                        metrics == null ? 0 : metrics.getCurrentThreadAllocatedBytes() - bytes);
            })).toList();
            long longest = 0, totalCpu = 0, totalBytes = 0;
            for (var result : results) {
                var measure = result.get(20, java.util.concurrent.TimeUnit.SECONDS);
                longest = Math.max(longest, measure.elapsedMs());
                totalCpu += measure.cpuNanos();
                totalBytes += measure.allocatedBytes();
            }
            System.out.printf("Biometrics: %d concurrent 128-d verifications, max %d ms%n", workers, longest);
            if (metrics != null) {
                System.out.printf("Biometrics: aggregate worker CPU %d ns, allocated %d bytes%n", totalCpu, totalBytes);
            }
            assertThat(jdbc.queryForObject("""
                    SELECT count(DISTINCT user_id) FROM biometric_captures WHERE tenant_id=? AND operation='CHECK_IN'
                    """, Integer.class, tenant)).isEqualTo(workers);
        } finally {
            pool.shutdownNow();
        }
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
                .hasSize(12 + DIMENSIONS * Float.BYTES + 16); // nonce, float32 vector, authentication tag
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
                vector(0, 1), proof.livenessPassed(), proof.maxAbsPoseDegrees(), proof.signature()));
        assertCode(send("/attendance/check-in", null, checkIn, 422), "INVALID_FACE_EVIDENCE");
        assertThat(count("attendance_events")).isZero();
    }

    @Test
    void outsideHeartbeatDoesNotDeductTimeEvenIfNextSignalIsMissing() throws Exception {
        Instant start = now.minusSeconds(9 * 3600);
        setShift(start, now.plusSeconds(60));
        enroll(1f, 0f, 200);
        UUID client = UUID.randomUUID();
        send("/attendance/check-in", null, action("CHECK_IN", client, branch, start, 1f, 0f), 200);
        platform.geofenceStages.clear();
        for (int offset : List.of(0, 180, 360)) {
            send("/attendance/heartbeat", null, Map.of("eventId", UUID.randomUUID(),
                    "clientSessionId", client, "clientTimestamp", start.plusSeconds(6 * 3600 + offset),
                    "insideBranchGeofence", false), 200);
        }
        assertThat(platform.geofenceStages).containsExactly(false, true);
        assertThat(count("attendance_geofence_alerts")).isEqualTo(1);
        assertThat(attendance.violations(() -> "employee",device)).anyMatch(v -> v.code().equals("OUT_OF_BOUNDS"));
        var pair = new com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.RosterPair(user, shift);
        var presence = attendance.presence(tenant, branch, List.of(pair), now).get(0);
        assertThat(presence.signalLost()).isTrue();
        assertThat(presence.lastHeartbeatAt()).isEqualTo(start.plusSeconds(6 * 3600 + 360));
        assertThat(attendance.presence(tenant, UUID.randomUUID(), List.of(pair), now).get(0).sessionId()).isNull();
        send("/attendance/check-out", null, action("CHECK_OUT", client, branch, now, 1f, 0f), 200);
        assertThat(jdbc.queryForObject("SELECT worked_minutes FROM attendance_sessions WHERE tenant_id=?",
                Integer.class, tenant)).isEqualTo(540);
        UUID decision = UUID.randomUUID();
        Runnable approve = () -> tx.executeWithoutResult(s -> corrections.applyVerifiedInterval(tenant, decision,
                presence.confirmedGeofenceAlert(),manager,start.plusSeconds(21600),start.plusSeconds(22500)));
        platform.failAudit = true;
        assertThatThrownBy(approve::run).hasMessageContaining("fixture audit failure");
        assertThat(count("attendance_verified_intervals")).isZero();
        platform.failAudit = false;
        approve.run();
        approve.run();
        assertThat(jdbc.queryForObject("SELECT worked_minutes FROM attendance_sessions WHERE tenant_id=?",
                Integer.class, tenant)).isEqualTo(525);
    }

    @Test
    void lockedPeriodApprovalForwardsOnlyOnceAndPreservesMinutes() throws Exception {
        Instant start = now.minusSeconds(3600);
        setShift(start,now.plusSeconds(60));
        enroll(1f,0f,200);
        UUID client = UUID.randomUUID();
        send("/attendance/check-in",null,action("CHECK_IN",client,branch,start,1f,0f),200);
        UUID alert = UUID.randomUUID();
        send("/attendance/heartbeat",null,Map.of("clientSessionId",client,"clientTimestamp",start.plusSeconds(600),
                "insideBranchGeofence",false,"eventId",alert),200);
        send("/attendance/heartbeat",null,Map.of("clientSessionId",client,"clientTimestamp",start.plusSeconds(780),
                "insideBranchGeofence",false,"eventId",UUID.randomUUID()),200);
        send("/attendance/check-out",null,action("CHECK_OUT",client,branch,now,1f,0f),200);
        platform.review = true;
        UUID decision = UUID.randomUUID();
        for (int retry=0; retry<2; retry++) {
            tx.executeWithoutResult(s -> corrections.applyVerifiedInterval(tenant,decision,alert,manager,
                    start.plusSeconds(600),start.plusSeconds(900)));
        }
        assertThat(jdbc.queryForObject("SELECT worked_minutes FROM attendance_sessions WHERE tenant_id=?",
                Integer.class,tenant)).isEqualTo(60);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM attendance_verified_intervals WHERE tenant_id=? AND forwarded",
                Integer.class,tenant)).isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE tenant_id=? AND action='ATTENDANCE_LOCKED_INTERVAL_FORWARDED'",
                Integer.class,tenant)).isOne();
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
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> corrections.decide(tenant, correctionId, manager, 0, true)))
                .hasMessage("INVALID_REQUEST");
        tx.executeWithoutResult(status -> corrections.requestSupplement(tenant, correctionId, manager, 0));
        send("/attendance/corrections/" + correctionId + "/supplement", null,
                Map.of("expectedVersion", 1, "checkIn", end.minusSeconds(3600)), 200);
        tx.executeWithoutResult(status -> corrections.decide(tenant, correctionId, manager, 2, true));
        assertThat(jdbc.queryForObject("SELECT worked_minutes FROM attendance_sessions WHERE tenant_id=?", Integer.class, tenant))
                .isEqualTo(60);
        assertThat(platform.appliedCorrections).isEqualTo(1);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> corrections.decide(tenant, correctionId, manager, 0, true)))
                .hasMessage("CORRECTION_VERSION_CONFLICT");
        assertThat(count("attendance_corrections")).isEqualTo(1);
    }

    @Test
    void shiftPolicyUsesCapturedTimesAndSurvivesScheduleChanges() throws Exception {
        Instant scheduledStart = now.minusSeconds(8*3600);
        Instant scheduledEnd = now.plusSeconds(600);
        setShift(scheduledStart, scheduledEnd);
        var policy = new AttendanceContextPort.Policy(5,5,5,10,10,null);
        platform.shift = new AttendanceContextPort.Shift(shift,branch,scheduledStart,scheduledEnd,"FLEXIBLE_DURATION",
                null,null,true,false,policy);
        enroll(1f,0f,200);
        UUID client = UUID.randomUUID();
        send("/attendance/check-in",null,action("CHECK_IN",client,branch,scheduledStart.plusSeconds(300),1f,0f),200);
        setShift(scheduledStart,scheduledEnd);
        for (int i=0; i<2; i++) {
            Instant begin = scheduledStart.plusSeconds(1800L*(i+1));
            send("/attendance/break/start",null,Map.of("eventId",UUID.randomUUID(),"clientSessionId",client,
                    "clientTimestamp",begin),200);
            send("/attendance/break/end",null,Map.of("eventId",UUID.randomUUID(),"clientSessionId",client,
                    "clientTimestamp",begin.plusSeconds(360)),200);
        }
        var outside = action("TEMP_OUT",client,branch,now.minusSeconds(1200),1f,0f);
        outside.put("reason","Delivery");
        send("/attendance/temp-out",null,outside,200);
        api.perform(get("/api/v1/attendance/active-session").principal(() -> "employee")
                        .header("X-Device-Id", device))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.timing.completedBreakSeconds").value(720))
                .andExpect(jsonPath("$.data.timing.maxBreakMinutes").value(10))
                .andExpect(jsonPath("$.data.timing.maxTempOutMinutes").value(10))
                .andExpect(jsonPath("$.data.timing.tempOutCount").value(1))
                .andExpect(jsonPath("$.data.timing.tempOutStartedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.timing.breakStartedAt").doesNotExist());
        api.perform(get("/api/v1/attendance/active-session").principal(() -> "other-tenant")
                        .header("X-Device-Id", device)).andExpect(status().isForbidden());
        var pair = new com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.RosterPair(user,shift);
        assertThat(attendance.presence(tenant,branch,List.of(pair),now.minusSeconds(600)).get(0).returnOverdue()).isTrue();
        send("/attendance/temp-in",null,action("TEMP_IN",client,branch,now.minusSeconds(300),1f,0f),200);
        send("/attendance/check-out",null,action("CHECK_OUT",client,branch,now,1f,0f),200);
        var flags = attendance.violations(() -> "employee",device);
        assertThat(flags).extracting(v -> v.code()).containsExactlyInAnyOrder("EARLY_LEAVE","BREAK_OVERRUN","TEMP_OUT_OVERRUN");
        assertThat(flags).filteredOn(v -> v.code().equals("BREAK_OVERRUN")).extracting(v -> v.awayMinutes()).containsExactly(2);
        assertThat(flags).filteredOn(v -> v.code().equals("TEMP_OUT_OVERRUN")).extracting(v -> v.awayMinutes()).containsExactly(5);
    }

    @Test
    void migrationFromPopulatedV5KeepsOldCorrectionReadable() {
        String schema = "upgrade_" + UUID.randomUUID().toString().replace("-","");
        var source = new org.springframework.jdbc.datasource.DriverManagerDataSource(
                M3TestDatabase.url(), M3TestDatabase.user(), M3TestDatabase.password());
        org.flywaydb.core.Flyway.configure().dataSource(source).schemas(schema).target("5").load().migrate();
        var config = new java.util.Properties();
        config.setProperty("currentSchema",schema);
        source.setConnectionProperties(config);
        var old = new JdbcTemplate(source);
        old.update("INSERT INTO organizations(id,name,org_type) VALUES (?,'old','OFFICE')",tenant);
        old.update("INSERT INTO branches(id,tenant_id,name,latitude,longitude,branch_type) VALUES (?,?,'B',0,0,'OFFICE')",
                branch,tenant);
        old.update("""
                INSERT INTO users(id,tenant_id,default_branch_id,employee_code,full_name,email,password_hash,role,employment_type)
                VALUES (?,?,?,'old','old','old@example.test','fixture','EMPLOYEE','MONTHLY_FIXED')
                """,user,tenant,branch);
        UUID correction = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        old.update("""
                INSERT INTO attendance_sessions(id,tenant_id,user_id,branch_id,status,check_in_at)
                VALUES (?,?,?,?,'PRESENT',?)
                """,session,tenant,user,branch,Timestamp.from(now.minusSeconds(900)));
        for (int i=0; i<3; i++) {
            String state = i==2 ? "PRESENT" : "OUT_OF_BOUNDS";
            old.update("""
                    INSERT INTO attendance_events(id,tenant_id,session_id,event_id,event_type,client_timestamp,
                        evidence_json,result_status,event_state) VALUES (?,?,?,?,'HEARTBEAT',?,'{}',?,?)
                    """,UUID.randomUUID(),tenant,session,UUID.randomUUID(),Timestamp.from(now.minusSeconds(540-i*180)),state,state);
        }
        old.update("""
                INSERT INTO attendance_corrections(id,tenant_id,user_id,reason,status,evidence_id)
                VALUES (?,?,?,'old','PENDING',?)
                """,correction,tenant,user,platform.photo);
        org.flywaydb.core.Flyway.configure().dataSource(source).schemas(schema).load().migrate();
        assertThat(old.queryForObject("SELECT evidence_id FROM attendance_corrections WHERE id=?", UUID.class,correction))
                .isEqualTo(platform.photo);
        assertThat(old.queryForObject("SELECT evidence_id FROM attendance_correction_evidence WHERE correction_id=?",
                UUID.class,correction)).isEqualTo(platform.photo);
        assertThat(old.queryForObject("SELECT signal_count FROM attendance_geofence_alerts WHERE session_id=?",
                Long.class,session)).isEqualTo(2L);
        assertThat(old.queryForObject("SELECT ended_at FROM attendance_geofence_alerts WHERE session_id=?",
                Timestamp.class,session).toInstant()).isEqualTo(now.minusSeconds(180));
    }

    @Test
    void twoAutoCloseWorkersRacingCheckoutRetainOneAcceptedCheckout() throws Exception {
        enroll(1f,0f,200);
        UUID client = UUID.randomUUID();
        send("/attendance/check-in",null,action("CHECK_IN",client,branch,now.minusSeconds(600),1f,0f),200);
        jdbc.update("UPDATE attendance_sessions SET scheduled_end_at=? WHERE tenant_id=?",Timestamp.from(now),tenant);
        var checkout = action("CHECK_OUT",client,branch,now,1f,0f);
        var pool = Executors.newFixedThreadPool(3);
        var gate = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.Callable<Void> close = () -> {
            gate.await();
            attendance.autoClose(tenant);
            return null;
        };
        try {
            var first = pool.submit(close);
            var second = pool.submit(close);
            var exit = pool.submit(() -> { gate.await(); return send("/attendance/check-out",null,checkout,200); });
            gate.countDown();
            first.get(10,java.util.concurrent.TimeUnit.SECONDS);
            second.get(10,java.util.concurrent.TimeUnit.SECONDS);
            assertThat(data(exit.get(10,java.util.concurrent.TimeUnit.SECONDS)).path("outcome").asText()).isEqualTo("CHECKED_OUT");
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT worked_minutes FROM attendance_sessions WHERE tenant_id=?",
                Integer.class,tenant)).isEqualTo(10);
        assertThat(count("attendance_events")).isEqualTo(2);
    }

    @Test
    void measuresWaitOnTheEmployeeLockDuringCheckIn() throws Exception {
        enroll(1f,0f,200);
        var body = action("CHECK_IN",UUID.randomUUID(),branch,now,1f,0f);
        var executor = Executors.newSingleThreadExecutor();
        try {
            var waiting = tx.execute(status -> {
                jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?,0))", rs -> null,
                        "attendance/"+tenant+"/"+user);
                var checkIn = executor.submit(() -> send("/attendance/check-in",null,body,200));
                long deadline = System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
                for (;;) {
                    Long waitMicros = jdbc.queryForObject("""
                            SELECT max(extract(epoch FROM (clock_timestamp()-l.waitstart))*1000000)::bigint
                            FROM pg_locks l WHERE l.locktype='advisory' AND NOT l.granted
                            AND pg_backend_pid()=ANY(pg_blocking_pids(l.pid))
                            """,Long.class);
                    if (waitMicros != null) {
                        System.out.printf("M3 blocked employee check-in observed after %d microseconds%n",waitMicros);
                        return checkIn;
                    }
                    if (System.nanoTime()>=deadline) throw new AssertionError("Expected blocked check-in");
                    java.util.concurrent.locks.LockSupport.parkNanos(1_000_000);
                }
            });
            assertThat(waiting.get(10,java.util.concurrent.TimeUnit.SECONDS)).contains("sessionId");
            assertThat(count("attendance_sessions")).isOne();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void branchPresenceBatchAndConcurrentShiftStart() throws Exception {
        // Run two different check-ins against the same user and shift, as during shift handover.
        enroll(1f,0f,200);
        var first = action("CHECK_IN", UUID.randomUUID(),branch,now,1f,0f);
        var second = action("CHECK_IN", UUID.randomUUID(),branch,now,1f,0f);
        var gate = new java.util.concurrent.CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> { gate.await(); return call("/attendance/check-in",null,first).getResponse().getStatus(); });
            var b = pool.submit(() -> { gate.await(); return call("/attendance/check-in",null,second).getResponse().getStatus(); });
            gate.countDown();
            assertThat(List.of(a.get(10,java.util.concurrent.TimeUnit.SECONDS), b.get(10,java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200,409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(count("attendance_sessions")).isOne();
        var pairs = new java.util.ArrayList<com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.RosterPair>();
        pairs.add(new com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.RosterPair(user,shift));
        for (int i = 1; i < 200; i++) {
            pairs.add(new com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.RosterPair(
                    UUID.randomUUID(),UUID.randomUUID(),now.minusSeconds(60),now.plusSeconds(3600),true));
        }
        long beforeQuery = System.nanoTime();
        var rows = attendance.presence(tenant,branch,pairs,now);
        long queryMillis = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-beforeQuery);
        assertThat(rows).hasSize(200);
        assertThat(rows).filteredOn(row -> "NO_CHECK_IN".equals(row.sessionStatus())).hasSize(199);
        System.out.printf("M3 presence fixture: 200 roster pairs, one active session, %d ms%n",queryMillis);
    }

    @Test
    void concurrentCheckInReplayCreatesOneEventAndOneSession() throws Exception {
        enroll(1f,0f,200);
        var checkIn = action("CHECK_IN",UUID.randomUUID(),branch,now,1f,0f);
        var start = new java.util.concurrent.CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<JsonNode> run = () -> {
                start.await();
                return data(send("/attendance/check-in",null,checkIn,200));
            };
            var first = pool.submit(run);
            var second = pool.submit(run);
            start.countDown();
            var a = first.get(10,java.util.concurrent.TimeUnit.SECONDS);
            var b = second.get(10,java.util.concurrent.TimeUnit.SECONDS);
            assertThat(a.path("sessionId")).isEqualTo(b.path("sessionId"));
            assertThat(a.path("idempotentReplay").asBoolean()).isNotEqualTo(b.path("idempotentReplay").asBoolean());
            assertThat(count("attendance_sessions")).isOne();
            assertThat(count("attendance_events")).isOne();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void oneOutsideSignalThenReturnKeepsFullTimeAndReplaysWithoutNotifyingAgain() throws Exception {
        Instant start = now.minusSeconds(32400);
        setShift(start,now.plusSeconds(60));
        enroll(1f,0f,200);
        UUID client = UUID.randomUUID();
        send("/attendance/check-in",null,action("CHECK_IN",client,branch,start,1f,0f),200);
        var first = Map.of("eventId",UUID.randomUUID(),"clientSessionId",client,
                "clientTimestamp",start.plusSeconds(21600),"insideBranchGeofence",false);
        platform.geofenceStages.clear();
        send("/attendance/heartbeat",null,first,200);
        send("/attendance/heartbeat",null,first,200);
        send("/attendance/heartbeat",null,Map.of("eventId",UUID.randomUUID(),"clientSessionId",client,
                "clientTimestamp",start.plusSeconds(21780),"insideBranchGeofence",true),200);
        assertThat(platform.geofenceStages).containsExactly(false);
        send("/attendance/check-out",null,action("CHECK_OUT",client,branch,now,1f,0f),200);
        assertThat(jdbc.queryForObject("SELECT worked_minutes FROM attendance_sessions WHERE tenant_id=?",
                Integer.class,tenant)).isEqualTo(540);
    }

    @Test
    void lateCorrectionKeepsNoticeTimeAndMultipleEvidenceAcrossReplay() throws Exception {
        platform.visibleAt = now.minusSeconds(49 * 3600);
        Map<String,Object> form = new HashMap<>(Map.of("workShiftId",shift,"reason","Missing event",
                "requestedCheckOut",now,"kind","OTHER","evidenceId",platform.photo,
                "additionalEvidenceIds",List.of(platform.document,platform.photo,platform.document)));
        UUID key = UUID.randomUUID();
        assertCode(send("/attendance/corrections",key,form,400),"INVALID_REQUEST");
        form.put("lateSubmissionReason","Device unavailable");
        String first = data(send("/attendance/corrections",key,form,200)).path("correctionId").asText();
        assertThat(data(send("/attendance/corrections",key,form,200)).path("correctionId").asText()).isEqualTo(first);
        assertThat(count("attendance_correction_evidence")).isEqualTo(1);
        assertThat(count("attendance_corrections")).isEqualTo(1);
        var details = corrections.review(tenant,UUID.fromString(first),manager);
        assertThat(details.evidenceIds()).containsExactlyInAnyOrder(platform.photo,platform.document);
        assertThat(details.notificationVisibleAt()).isEqualTo(platform.visibleAt);
        assertThatThrownBy(() -> corrections.review(tenant,UUID.fromString(first),UUID.randomUUID())).hasMessage("FORBIDDEN");
        form.put("additionalEvidenceIds",List.of(UUID.randomUUID()));
        assertCode(send("/attendance/corrections",UUID.randomUUID(),form,422),"CORRECTION_EVIDENCE_REQUIRED");
    }

    @Test
    void verifiesAbsenceOnlyAfterSyncWindowAndAuthorizedConfirmation() {
        Instant end = now.minusSeconds(90_000);
        setShift(end.minusSeconds(3600),end);
        var pair = new com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.RosterPair(
                user,shift,end.minusSeconds(3600),end,true);
        assertThat(attendance.presence(tenant,branch,List.of(pair),end.plusSeconds(86400)).get(0).sessionStatus())
                .isEqualTo("NO_CHECK_IN");
        assertThat(attendance.presence(tenant,branch,List.of(pair),now).get(0).sessionStatus()).isEqualTo("ABSENCE_REVIEW");
        UUID decision = UUID.randomUUID();
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> corrections.confirmAbsence(tenant,user,shift,user,decision)))
                .hasMessage("FORBIDDEN");
        tx.executeWithoutResult(s -> corrections.confirmAbsence(tenant,user,shift,manager,decision));
        assertThat(attendance.presence(tenant,branch,List.of(pair),now).get(0).sessionStatus()).isEqualTo("ABSENT");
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

    @Test
    void signedEnrollmentConflictsAndEarlierCaptureCannotConsumeGrant() throws Exception {
        UUID key=UUID.randomUUID();
        send("/biometrics/enroll",key,Map.of("face",face("ENROLL",key,now,1,0,UUID.randomUUID())),200);
        assertCode(send("/biometrics/enroll",key,Map.of("face",
                face("ENROLL",key,now,0,1,UUID.randomUUID())),409),"IDEMPOTENCY_CONFLICT");
        UUID approval=UUID.randomUUID();
        tx.executeWithoutResult(x->reenrollment.approve(tenant,user,manager,approval));
        UUID next=UUID.randomUUID();
        assertCode(send("/biometrics/enroll",next,Map.of("face",
                face("ENROLL",next,now.minusSeconds(1),0,1,UUID.randomUUID())),422),"INVALID_FACE_EVIDENCE");
        assertCode(send("/biometrics/enroll",next,Map.of("face",
                signedFace("ENROLL",next,Instant.now().truncatedTo(ChronoUnit.MILLIS),UUID.randomUUID(),
                        "different-model",vector(0, 1))),422),"FACE_MODEL_MISMATCH");
        assertCode(send("/biometrics/enroll",next,Map.of("face",
                signedFace("ENROLL",next,Instant.now().truncatedTo(ChronoUnit.MILLIS),UUID.randomUUID(),
                        MODEL,vector(1, 0).subList(0, DIMENSIONS - 1))),422),"FACE_MODEL_MISMATCH");
        enroll(0,1,200);
        assertThat(count("audit_logs")).isEqualTo(3);
    }

    @Test
    void oneReplacementGrantHasExactlyOneConcurrentWinner() throws Exception {
        enroll(1,0,200);
        tx.executeWithoutResult(x->reenrollment.approve(tenant,user,manager,UUID.randomUUID()));
        var gate=new java.util.concurrent.CyclicBarrier(2);
        var pool=Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Integer> replace=()->{
                UUID key=UUID.randomUUID();
                var evidence=face("ENROLL",key,Instant.now().truncatedTo(ChronoUnit.MILLIS),0,1,UUID.randomUUID());
                gate.await(10,java.util.concurrent.TimeUnit.SECONDS);
                return call("/biometrics/enroll",key,Map.of("face",evidence)).getResponse().getStatus();
            };
            var attempts=pool.invokeAll(List.of(replace,replace),20,java.util.concurrent.TimeUnit.SECONDS);
            assertThat(List.of(attempts.get(0).get(),attempts.get(1).get())).containsExactlyInAnyOrder(200,409);
            assertThat(jdbc.queryForObject("select revision from face_profiles where tenant_id=?",Long.class,tenant)).isEqualTo(2L);
            assertThat(count("audit_logs")).isEqualTo(3);
        } finally { pool.shutdownNow(); }
    }

    @Test
    void competingCorrectionDecisionsApplyExactlyOnce() throws Exception {
        var body=Map.of("workShiftId",shift,"reason","missing","kind","OTHER","evidenceId",platform.photo,
                "requestedCheckIn",now.minusSeconds(300),"requestedCheckOut",now);
        UUID id=UUID.fromString(data(send("/attendance/corrections",UUID.randomUUID(),body,200))
                .path("correctionId").asText());
        var pool=Executors.newFixedThreadPool(2);
        var gate=new java.util.concurrent.CyclicBarrier(2);
        try {
            var attempts=List.of(true,false).stream().map(approve->pool.submit(()->{
                gate.await(10,java.util.concurrent.TimeUnit.SECONDS);
                try {
                    tx.executeWithoutResult(x->corrections.decide(tenant,id,manager,0,approve,"reviewed"));
                    return approve?"APPROVED":"REJECTED";
                } catch (com.smartattendance.modules.attendance.internal.domain.AttendanceFailure failure) {
                    return failure.code().name();
                }
            })).toList();
            String status=attempts.get(0).get(15,java.util.concurrent.TimeUnit.SECONDS);
            String other=attempts.get(1).get(15,java.util.concurrent.TimeUnit.SECONDS);
            String stored=jdbc.queryForObject("select status from attendance_corrections where id=?",String.class,id);
            assertThat(stored).isIn("APPROVED","REJECTED");
            assertThat(List.of(status,other)).containsExactlyInAnyOrder(stored,"CORRECTION_VERSION_CONFLICT");
            assertThat(count("attendance_sessions")).isEqualTo(stored.equals("APPROVED")?1:0);
            assertThat(count("audit_logs")).isEqualTo(1);
        } finally { pool.shutdownNow(); }
    }

    @Test
    void delayedHeartbeatAndReplayDoNotOverrideNewerSignal() throws Exception {
        enroll(1,0,200);
        UUID client=UUID.randomUUID();
        send("/attendance/check-in",null,action("CHECK_IN",client,branch,now.minusSeconds(1800),1,0),200);
        var old=Map.of("eventId",UUID.randomUUID(),"clientSessionId",client,
                "clientTimestamp",now.minusSeconds(360),"insideBranchGeofence",false);
        send("/attendance/heartbeat",null,old,200);
        send("/attendance/heartbeat",null,Map.of("eventId",UUID.randomUUID(),"clientSessionId",client,
                "clientTimestamp",now.minusSeconds(180),"insideBranchGeofence",true),200);
        send("/attendance/heartbeat",null,old,200);
        assertCode(send("/attendance/heartbeat",null,Map.of("eventId",UUID.randomUUID(),"clientSessionId",client,
                "clientTimestamp",now.minusSeconds(240),"insideBranchGeofence",false),422),"EVENT_OUT_OF_ORDER");
        var pair=new com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.RosterPair(user,shift);
        var current=attendance.presence(tenant,branch,List.of(pair),now).get(0);
        assertThat(current.lastHeartbeatAt()).isEqualTo(now.minusSeconds(180));
        assertThat(current.signalLost()).isFalse();
        assertThat(count("attendance_events")).isEqualTo(3);
    }

    @Test
    void shiftStartBurstKeepsOneSessionAndOneVerifiedEvent() throws Exception {
        enroll(1,0,200);
        var gate=new java.util.concurrent.CyclicBarrier(8);
        var pool=Executors.newFixedThreadPool(8);
        try {
            var tasks=new java.util.ArrayList<java.util.concurrent.Callable<Integer>>();
            for (int i=0;i<32;i++) {
                var attempt=action("CHECK_IN",UUID.randomUUID(),branch,now,1,0);
                tasks.add(()->{
                    gate.await(15,java.util.concurrent.TimeUnit.SECONDS);
                    return call("/attendance/check-in",null,attempt).getResponse().getStatus();
                });
            }
            long start=System.nanoTime();
            var results=pool.invokeAll(tasks,45,java.util.concurrent.TimeUnit.SECONDS);
            int accepted=0;
            for (var result:results) {
                int code=result.get();
                assertThat(code).isIn(200,409);
                if (code==200) accepted++;
            }
            assertThat(accepted).isOne();
            assertThat(count("attendance_sessions")).isOne();
            assertThat(count("attendance_events")).isOne();
            System.out.printf("M3 burst: 32 attempts, 8 workers, %d ms%n",(System.nanoTime()-start)/1_000_000);
        } finally { pool.shutdownNow(); }
    }

    @Test
    void lateExceptionUsesRealPayrollLockAndCannotReplaceSettledAttendance() throws Exception {
        var from=java.time.LocalDate.of(2025,12,1);
        var to=from.plusDays(30);
        var start=Instant.parse("2025-12-01T08:00:00Z");
        var end=start.plusSeconds(28800);
        setShift(start,end);
        var id=UUID.randomUUID();
        jdbc.update("""
            insert into attendance_sessions(id,tenant_id,work_shift_id,user_id,branch_id,status,check_in_at,check_out_at,
                scheduled_start_at,scheduled_end_at,break_policy,last_event_at,worked_minutes)
            values (?,?,?,?,?,'CHECKED_OUT',?,?,?,?,'NONE',?,480)
            """,id,tenant,shift,user,branch,Timestamp.from(start),Timestamp.from(end),Timestamp.from(start),
                Timestamp.from(end),Timestamp.from(end));
        platform.visibleAt=now.minusSeconds(49*3600);
        var form=Map.of("sessionId",id,"workShiftId",shift,"reason","fixture","requestedCheckOut",end.minusSeconds(3600),
                "kind","OTHER","evidenceId",platform.photo,"lateSubmissionReason","late fixture");
        var correction=UUID.fromString(data(send("/attendance/corrections",UUID.randomUUID(),form,200))
                .path("correctionId").asText());
        var admin=new PayrollAccess.Actor(tenant,manager,"ADMIN",Set.of(branch),null);
        var employee=new PayrollAccess.Actor(tenant,user,"EMPLOYEE",Set.of(branch),device);
        var source=org.mockito.Mockito.mock(PayrollContextPort.class);
        var segment=new PayrollContextPort.Shift(shift,shift,branch,start,end,28800,28800,28800,
                false,false,false,false,null,List.of(),List.of(),List.of());
        var cycle=new PayrollContextPort.Cycle(user,branch,from,to,to,"MONTHLY_FIXED",List.of(segment),List.of(),List.of());
        org.mockito.Mockito.when(source.branchesForAssignments(tenant,Set.of(user),from,to)).thenReturn(Set.of(branch));
        for (boolean lock:List.of(false,true))
            org.mockito.Mockito.when(source.load(admin,from,to,null,lock)).thenReturn(
                    new PayrollContextPort.Snapshot("v",java.time.ZoneOffset.UTC,true,List.of(cycle)));
        var service=new PayrollRunService(new PayrollStore(jdbc,new Vault(json,Base64.getEncoder().encodeToString(new byte[32]))),
                payrollAttendance,source,mobile->mobile?employee:admin);
        platform.lockLookup=service;
        var policy=new Commands.Policy("fixture",Commands.Mode.MONTHLY_FIXED,java.math.BigDecimal.valueOf(12000000),
                Commands.Rule.ACTUAL_MINUTES,from,to,List.of(user),0L);
        tx.executeWithoutResult(x->service.policy(UUID.randomUUID(),policy,UUID.randomUUID()));
        tx.executeWithoutResult(x->service.close(new Commands.Run(from,to,null,null,null),UUID.randomUUID()));
        var before=service.slips(device);
        assertThat(before).hasSize(1);
        assertThat(before.get(0).regularMinutes()).isEqualTo(480);
        tx.executeWithoutResult(x->corrections.decide(tenant,correction,manager,0,true));
        assertThat(platform.forwarded).isOne();
        assertThat(service.slips(device)).isEqualTo(before);
        assertThat(jdbc.queryForObject("select worked_minutes from attendance_sessions where id=?",Integer.class,id))
                .isEqualTo(480);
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

    private static List<Float> vector(float x, float y) {
        var values = new java.util.ArrayList<>(java.util.Collections.nCopies(DIMENSIONS, 0f));
        values.set(0, x);
        values.set(DIMENSIONS - 1, y);
        return values;
    }

    private FaceEvidence face(String operation, UUID request, Instant captured, float x, float y, UUID capture) throws Exception {
        return signedFace(operation, request, captured, capture, MODEL, vector(x, y));
    }

    private FaceEvidence signedFace(String operation, UUID request, Instant captured, UUID capture,
                                    String model,List<Float> values) throws Exception {
        return signedFace(operation, request, captured, capture, model, values, 0);
    }

    private FaceEvidence signedFace(String operation, UUID request, Instant captured, UUID capture,
                                    String model, List<Float> values, int pose) throws Exception {
        return new SignedFaceFixture(tenant, user, device, signingKey)
                .sign(operation, request, captured, capture, model, values, pose);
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
        record Binding(UUID device, ECPublicKey key) {}
        final Map<UUID, Binding> employees = new HashMap<>();
        boolean review, replaced, failAudit, storageUnavailable;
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
            Binding binding = employees.get(userId);
            if (binding != null && tenant.equals(tenantId) && binding.device().equals(deviceId)) {
                return Optional.of(binding.key());
            }
            return tenant.equals(tenantId) && user.equals(userId) && device.equals(deviceId)
                    ? Optional.of(key) : Optional.empty();
        }

        @Override public boolean canApproveReenrollment(UUID tenantId, UUID approverId, UUID userId) {
            return tenant.equals(tenantId) && manager.equals(approverId) && user.equals(userId);
        }

        @Override public void appendAudit(UUID tenantId, AuditEntry entry) {
            // Drop only this transaction's connection after the profile and receipt writes.
            if (storageUnavailable) {
                jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
                    connection.abort(Runnable::run);
                    return null;
                });
            }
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
        @Override public boolean eligibleForAbsence(UUID tenant, UUID user, UUID shift) { return true; }
        @Override public Map<UUID,List<com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.RosterPair>>
        employeePresenceRoster(UUID tenant, UUID user, Instant asOf) {
            if (!this.tenant.equals(tenant) || !this.user.equals(user)) return Map.of();
            return Map.of(branch,List.of(new com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.RosterPair(
                    user,shift.id(),shift.startsAt(),shift.endsAt(),true)));
        }
        @Override public void enqueueMissingCheckout(UUID tenant, UUID user, UUID branch, UUID shift, UUID session) {}
        @Override public UUID systemActor(UUID tenant) { return manager; }
        @Override public boolean previousDeviceWasReplaced(UUID tenant, UUID user, UUID currentDevice) { return replaced; }
        UUID photo, document;
        Instant visibleAt;
        @Override public boolean ownsEvidence(UUID tenant, UUID user, UUID evidenceId) {
            return this.tenant.equals(tenant) && this.user.equals(user) && (photo.equals(evidenceId) || document.equals(evidenceId));
        }
        @Override public boolean ownsPhoto(UUID tenant, UUID user, UUID evidenceId) {
            return ownsEvidence(tenant,user,evidenceId) && photo.equals(evidenceId);
        }
        final java.util.List<Boolean> geofenceStages = new java.util.ArrayList<>();
        @Override public void enqueueGeofenceNotice(UUID tenant, UUID user, UUID branch, UUID shift, UUID alert,
                                                   Instant captured, boolean confirmed) {
            geofenceStages.add(confirmed);
        }
        @Override public Optional<Instant> firstCorrectionNoticeVisibleAt(UUID tenant, UUID user, UUID shift) {
            return Optional.ofNullable(visibleAt);
        }
        @Override public void enqueue(Adjustment adjustment) {}
        @Override public boolean mayDecide(UUID tenantId, UUID approver, UUID givenBranch) {
            return tenant.equals(tenantId) && manager.equals(approver) && branch.equals(givenBranch);
        }
        PayrollQueryPort lockLookup;
        int forwarded;
        @Override public boolean forwardIfPeriodLocked(Adjustment adjustment) {
            if (lockLookup!=null && lockLookup.locked(adjustment.tenant(),adjustment.user(),adjustment.shift())) {
                forwarded++;
                return true;
            }
            appliedCorrections++;
            return false;
        }
        @Override public boolean forwardIntervalIfPeriodLocked(UUID tenant,UUID user,UUID shift,UUID session,UUID decision,
                                                              UUID alert,UUID approver,Instant start,Instant end) {
            return review;
        }
    }
}
