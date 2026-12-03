package com.smartattendance.stub;

import com.smartattendance.shared.ApiEnvelope;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * =========================================================================
 * [STUB FOR JOINT TESTING — REPLACE WITH M2 (scheduling) & M3 (attendance)]
 * =========================================================================
 * Backend mẫu Slice 2 chạy in-memory (profile: dev-stub) bám sát 100%
 * docs/API_CONTRACTS.md cho:
 * - GET  /api/v1/shifts/my-upcoming (Ca hành chính / Ca gãy 4h-6h / Ca đêm)
 * - POST /api/v1/attendance/check-in (Idempotent theo eventId + clientSessionId)
 * - POST /api/v1/attendance/check-out
 * - POST /api/v1/attendance/break/start & /break/end
 * - POST /api/v1/attendance/temp-out & /temp-in
 * - POST /api/v1/attendance/heartbeat (không phạt khi ON_BREAK hoặc TEMP_OUT)
 */
@RestController
@RequestMapping("/api/v1")
@Profile("dev-stub")
public class Slice2StubController {

    private static final String STUB_MODE = "DEV_STUB_FOR_JOINT_TESTING";

    private final Map<String, SessionState> sessionsById = new ConcurrentHashMap<>();
    private final Map<String, String> clientSessionToServerSession = new ConcurrentHashMap<>();
    private final Map<String, CheckInData> idempotentCheckIns = new ConcurrentHashMap<>();

    public record WorkShiftDto(
            String id,
            String branchId,
            String title,
            String scheduledStartAt,
            String scheduledEndAt,
            boolean crossesMidnight,
            String breakPolicy,
            boolean heartbeatEnabled,
            String status
    ) {}

    public record CheckInRequest(
            String eventId,
            String clientSessionId,
            String workShiftId,
            String branchId,
            String clientTimestamp,
            boolean mockLocation,
            boolean livenessPassed,
            double faceScore
    ) {}

    public record SessionActionRequest(String eventId, String sessionId, String clientSessionId, String clientTimestamp, String reason) {}
    public record HeartbeatRequest(String eventId, String sessionId, String clientSessionId, String clientTimestamp, boolean insideBranchGeofence) {}

    public record CheckInData(String sessionId, String clientSessionId, String status, String breakPolicy, boolean idempotentReplay) {}
    public record SessionStatusData(String sessionId, String status, String message) {}

    private static class SessionState {
        final String sessionId;
        final String clientSessionId;
        final String breakPolicy;
        volatile String status;

        SessionState(String sessionId, String clientSessionId, String breakPolicy, String status) {
            this.sessionId = sessionId;
            this.clientSessionId = clientSessionId;
            this.breakPolicy = breakPolicy;
            this.status = status;
        }
    }

    @GetMapping("/shifts/my-upcoming")
    public ResponseEntity<ApiEnvelope<List<WorkShiftDto>>> getMyUpcomingShifts(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (authHeader == null || !authHeader.startsWith("Bearer STUB_")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiEnvelope.fail("AUTH_TOKEN_EXPIRED", "Thiếu hoặc hết hạn JWT.", false, Map.of(), STUB_MODE));
        }

        String today = LocalDate.now().toString();
        String tomorrow = LocalDate.now().plusDays(1).toString();

        if (authHeader.startsWith("Bearer STUB_EMP_CF_FT_")) {
            // Quán Cafe Full-time: làm 8h cố định/hành chính tại quán
            List<WorkShiftDto> cafeFulltimeShifts = List.of(
                    new WorkShiftDto("sh-cafe-ft-1", "br-cafe-q1", "Ca Toàn Thời Gian Quán Cafe (08:00 - 17:00)",
                            today + "T08:00:00+07:00", today + "T17:00:00+07:00",
                            false, "FIXED_WINDOW", true, "SCHEDULED")
            );
            return ResponseEntity.ok(ApiEnvelope.ok(cafeFulltimeShifts, STUB_MODE));
        }

        if (authHeader.startsWith("Bearer STUB_EMP_OFF_") || (authHeader.startsWith("Bearer STUB_MGR_") && "OFFICE".equals(Slice1StubController.getCurrentOrgType()))
                || authHeader.startsWith("Bearer STUB_MGR_") && !"CAFE".equals(Slice1StubController.getCurrentOrgType())) {
            // Công ty: 1 ca hành chính có nghỉ trưa FIXED_WINDOW
            List<WorkShiftDto> officeShifts = List.of(
                    new WorkShiftDto("sh-office-1", "br-office-hq", "Ca Hành Chính (08:00 - 17:30)",
                            today + "T08:00:00+07:00", today + "T17:30:00+07:00",
                            false, "FIXED_WINDOW", true, "SCHEDULED")
            );
            return ResponseEntity.ok(ApiEnvelope.ok(officeShifts, STUB_MODE));
        }

        // Quán Cafe Part-time: 2 ca gãy 4h + 1 ca đêm qua 00:00
        List<WorkShiftDto> cafeShifts = List.of(
                new WorkShiftDto("sh-cafe-morning", "br-cafe-q1", "Ca Gãy Sáng (07:00 - 11:00)",
                        today + "T07:00:00+07:00", today + "T11:00:00+07:00",
                        false, "NONE", true, "SCHEDULED"),
                new WorkShiftDto("sh-cafe-evening", "br-cafe-q1", "Ca Gãy Tối (18:00 - 22:00)",
                        today + "T18:00:00+07:00", today + "T22:00:00+07:00",
                        false, "NONE", true, "SCHEDULED"),
                new WorkShiftDto("sh-cafe-night", "br-cafe-q1", "Ca Đêm (22:00 - 06:00)",
                        today + "T22:00:00+07:00", tomorrow + "T06:00:00+07:00",
                        true, "FLEXIBLE_DURATION", true, "SCHEDULED")
        );
        return ResponseEntity.ok(ApiEnvelope.ok(cafeShifts, STUB_MODE));
    }

    @PostMapping("/attendance/check-in")
    public ResponseEntity<ApiEnvelope<CheckInData>> checkIn(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Simulate-Error", required = false) String simulateError,
            @RequestBody CheckInRequest req
    ) {
        if ("503".equals(simulateError)) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiEnvelope.fail("TRANSIENT_ERROR", "Giả lập 503 cho Offline Queue.", true, Map.of(), STUB_MODE));
        }
        if (authHeader == null || !authHeader.startsWith("Bearer STUB_")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiEnvelope.fail("AUTH_TOKEN_EXPIRED", "Thiếu hoặc hết hạn JWT.", false, Map.of(), STUB_MODE));
        }
        if (req == null || req.eventId() == null || req.eventId().isBlank()) {
            return ResponseEntity.badRequest()
                    .body(ApiEnvelope.fail("INVALID_REQUEST", "Thiếu eventId (Idempotency Key).", false, Map.of(), STUB_MODE));
        }

        // Idempotency Check (BR-005): Gửi trùng eventId trả về kết quả cũ 200 OK
        CheckInData existing = idempotentCheckIns.get(req.eventId());
        if (existing != null) {
            CheckInData replay = new CheckInData(existing.sessionId(), existing.clientSessionId(), existing.status(), existing.breakPolicy(), true);
            return ResponseEntity.ok(ApiEnvelope.ok(replay, STUB_MODE));
        }

        if (req.mockLocation()) {
            return ResponseEntity.unprocessableEntity()
                    .body(ApiEnvelope.fail("MOCK_LOCATION_REJECTED", "Phát hiện giả lập GPS (Fake GPS).", false, Map.of(), STUB_MODE));
        }
        if (!req.livenessPassed() || req.faceScore() < 0.85) {
            return ResponseEntity.unprocessableEntity()
                    .body(ApiEnvelope.fail("FACE_NOT_MATCHED", "Xác thực khuôn mặt 1:1 không đạt ngưỡng 0.85.", false, Map.of(), STUB_MODE));
        }

        String sessionId = "sess-" + UUID.randomUUID();
        String clientSid = req.clientSessionId() != null ? req.clientSessionId() : sessionId;
        String breakPolicy = "sh-office-1".equals(req.workShiftId()) ? "FIXED_WINDOW"
                : ("sh-cafe-night".equals(req.workShiftId()) ? "FLEXIBLE_DURATION" : "NONE");

        SessionState state = new SessionState(sessionId, clientSid, breakPolicy, "PRESENT");
        sessionsById.put(sessionId, state);
        clientSessionToServerSession.put(clientSid, sessionId);

        CheckInData data = new CheckInData(sessionId, clientSid, "PRESENT", breakPolicy, false);
        idempotentCheckIns.put(req.eventId(), data);

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiEnvelope.ok(data, STUB_MODE));
    }

    @PostMapping("/attendance/break/start")
    public ResponseEntity<ApiEnvelope<SessionStatusData>> startBreak(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody SessionActionRequest req
    ) {
        return transitionSession(authHeader, req, "ON_BREAK", "Đã bắt đầu nghỉ giữa ca (tạm dừng cảnh báo Heartbeat).");
    }

    @PostMapping("/attendance/break/end")
    public ResponseEntity<ApiEnvelope<SessionStatusData>> endBreak(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody SessionActionRequest req
    ) {
        return transitionSession(authHeader, req, "PRESENT", "Đã kết thúc nghỉ giữa ca.");
    }

    @PostMapping("/attendance/temp-out")
    public ResponseEntity<ApiEnvelope<SessionStatusData>> tempOut(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody SessionActionRequest req
    ) {
        return transitionSession(authHeader, req, "TEMPORARILY_AWAY", "Đã ghi nhận ra ngoài tạm thời (không phạt rời vùng).");
    }

    @PostMapping("/attendance/temp-in")
    public ResponseEntity<ApiEnvelope<SessionStatusData>> tempIn(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody SessionActionRequest req
    ) {
        return transitionSession(authHeader, req, "PRESENT", "Đã quay lại làm việc.");
    }

    @PostMapping("/attendance/check-out")
    public ResponseEntity<ApiEnvelope<SessionStatusData>> checkOut(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody SessionActionRequest req
    ) {
        return transitionSession(authHeader, req, "CHECKED_OUT", "Check-out thành công lúc " + Instant.now());
    }

    @PostMapping("/attendance/heartbeat")
    public ResponseEntity<ApiEnvelope<SessionStatusData>> heartbeat(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody HeartbeatRequest req
    ) {
        if (authHeader == null || !authHeader.startsWith("Bearer STUB_")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiEnvelope.fail("AUTH_TOKEN_EXPIRED", "Thiếu hoặc hết hạn JWT.", false, Map.of(), STUB_MODE));
        }
        SessionState state = resolveSession(req.sessionId(), req.clientSessionId());
        if (state == null || "CHECKED_OUT".equals(state.status)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiEnvelope.fail("SESSION_ALREADY_CLOSED", "Phiên làm việc đã kết thúc.", false, Map.of(), STUB_MODE));
        }
        // BR-004: Đang ON_BREAK hoặc TEMPORARILY_AWAY hợp lệ thì KHÔNG phạt OUT_OF_BOUNDS
        if ("ON_BREAK".equals(state.status) || "TEMPORARILY_AWAY".equals(state.status)) {
            return ResponseEntity.ok(ApiEnvelope.ok(new SessionStatusData(state.sessionId, state.status, "Đang nghỉ / ra ngoài hợp lệ."), STUB_MODE));
        }
        String evaluated = req.insideBranchGeofence() ? "PRESENT" : "OUT_OF_BOUNDS";
        return ResponseEntity.ok(ApiEnvelope.ok(new SessionStatusData(state.sessionId, evaluated,
                "PRESENT".equals(evaluated) ? "Trong vùng chi nhánh." : "Cảnh báo: Ngoài vùng chi nhánh!"), STUB_MODE));
    }

    private ResponseEntity<ApiEnvelope<SessionStatusData>> transitionSession(
            String authHeader, SessionActionRequest req, String targetStatus, String msg
    ) {
        if (authHeader == null || !authHeader.startsWith("Bearer STUB_")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiEnvelope.fail("AUTH_TOKEN_EXPIRED", "Thiếu hoặc hết hạn JWT.", false, Map.of(), STUB_MODE));
        }
        SessionState state = resolveSession(req.sessionId(), req.clientSessionId());
        if (state == null || "CHECKED_OUT".equals(state.status)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiEnvelope.fail("SESSION_ALREADY_CLOSED", "Không tìm thấy phiên mở hoặc phiên đã đóng.", false, Map.of(), STUB_MODE));
        }
        state.status = targetStatus;
        return ResponseEntity.ok(ApiEnvelope.ok(new SessionStatusData(state.sessionId, state.status, msg), STUB_MODE));
    }

    private SessionState resolveSession(String sessionId, String clientSessionId) {
        if (sessionId != null && sessionsById.containsKey(sessionId)) {
            return sessionsById.get(sessionId);
        }
        if (clientSessionId != null && clientSessionToServerSession.containsKey(clientSessionId)) {
            return sessionsById.get(clientSessionToServerSession.get(clientSessionId));
        }
        return null;
    }
}
