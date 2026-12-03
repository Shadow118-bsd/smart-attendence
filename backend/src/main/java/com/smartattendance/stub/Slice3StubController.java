package com.smartattendance.stub;

import com.smartattendance.shared.ApiEnvelope;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * =========================================================================
 * [STUB FOR JOINT TESTING — REPLACE WITH M2 & M3 REAL IMPLEMENTATION]
 * =========================================================================
 * Backend mẫu Slice 3 chạy in-memory (profile: dev-stub) bám sát 100%
 * docs/API_CONTRACTS.md cho:
 * - POST /api/v1/attendance/corrections (Giải trình / bổ sung công)
 * - POST /api/v1/requests & GET /api/v1/requests/my (LEAVE, OVERTIME, SHIFT_SWAP, CORRECTION)
 * - GET  /api/v1/approvals/pending & POST /api/v1/approvals/{id}/decision (RBAC + Optimistic Locking 409)
 * - POST /api/v1/payroll/runs (Chốt lương 2 chế độ: MONTHLY_FIXED vs HOURLY_SHIFT)
 * - GET  /api/v1/payroll/my-timesheets & GET /api/v1/payroll/my-payslips
 */
@RestController
@RequestMapping("/api/v1")
@Profile("dev-stub")
public class Slice3StubController {

    private static final String STUB_MODE = "DEV_STUB_FOR_JOINT_TESTING";

    private final Map<String, HrRequestDto> requests = new ConcurrentHashMap<>();
    private final List<String> auditLogActions = new CopyOnWriteArrayList<>();

    public record CorrectionRequest(
            String sessionId,
            String clientSessionId,
            String requestedCheckIn,
            String requestedCheckOut,
            String reason
    ) {}

    public record SubmitRequest(String requestType, String summary, String startAt, String endAt, String reason) {}
    public record ApprovalDecisionRequest(String decision, long expectedVersion, String comment) {}
    public record PayrollRunRequest(String periodStart, String periodEnd) {}

    public record HrRequestDto(
            String id,
            String requesterId,
            String requesterName,
            String requestType,
            String summary,
            String reason,
            String status,
            long version,
            String createdAt
    ) {}

    public record TimesheetDto(
            String periodLabel,
            String employmentType,
            int totalShifts,
            int regularMinutes,
            int otMinutes,
            int nightMinutes,
            int lateMinutes
    ) {}

    public record PayslipDto(
            String id,
            String periodLabel,
            String employmentType,
            BigDecimal baseRateOrSalary,
            int regularMinutes,
            int otMinutes,
            int nightMinutes,
            BigDecimal grossAmount,
            BigDecimal deductionAmount,
            BigDecimal netAmount,
            String status
    ) {}

    public record PayrollRunData(String payrollRunId, String periodStart, String periodEnd, int payslipCount, String status) {}

    public Slice3StubController() {
        // Seed 1 đơn sẵn để Manager test duyệt ngay
        HrRequestDto seeded = new HrRequestDto(
                "req-seed-001",
                "u-cafe-01",
                "Nguyễn Barista",
                "SHIFT_SWAP",
                "Đổi ca gãy sáng 07:00-11:00 ngày 05/12",
                "Có lịch thi giữa kỳ",
                "PENDING",
                0L,
                Instant.now().toString()
        );
        requests.put(seeded.id(), seeded);
    }

    @PostMapping("/attendance/corrections")
    public ResponseEntity<ApiEnvelope<HrRequestDto>> submitCorrection(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody CorrectionRequest req
    ) {
        if (!isValidStubToken(authHeader)) {
            return unauthorized();
        }
        if (req == null || req.reason() == null || req.reason().isBlank()) {
            return ResponseEntity.badRequest()
                    .body(ApiEnvelope.fail("INVALID_REQUEST", "Vui lòng nhập lý do giải trình công.", false, Map.of(), STUB_MODE));
        }

        boolean isMgr = isManagerToken(authHeader);
        HrRequestDto item = new HrRequestDto(
                "req-corr-" + UUID.randomUUID().toString().substring(0, 8),
                isMgr ? "u-mgr-01" : "u-cafe-01",
                isMgr ? "Trần Quản Lý" : "Nguyễn Barista",
                "CORRECTION",
                "Giải trình bổ sung công (" + (req.requestedCheckOut() != null ? req.requestedCheckOut() : "Quên checkout") + ")",
                req.reason().trim(),
                "PENDING",
                0L,
                Instant.now().toString()
        );
        requests.put(item.id(), item);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiEnvelope.ok(item, STUB_MODE));
    }

    @PostMapping("/requests")
    public ResponseEntity<ApiEnvelope<HrRequestDto>> submitRequest(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody SubmitRequest req
    ) {
        if (!isValidStubToken(authHeader)) {
            return unauthorized();
        }
        if (req == null || req.requestType() == null || req.reason() == null || req.reason().isBlank()) {
            return ResponseEntity.badRequest()
                    .body(ApiEnvelope.fail("INVALID_REQUEST", "Thiếu loại đơn hoặc lý do.", false, Map.of(), STUB_MODE));
        }
        String type = req.requestType().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("LEAVE", "OVERTIME", "SHIFT_SWAP", "CORRECTION", "RESIGNATION").contains(type)) {
            return ResponseEntity.unprocessableEntity()
                    .body(ApiEnvelope.fail("UNSUPPORTED_REQUEST_TYPE", "Loại đơn không hợp lệ: " + type, false, Map.of(), STUB_MODE));
        }

        boolean isMgr = isManagerToken(authHeader);
        HrRequestDto item = new HrRequestDto(
                "req-" + UUID.randomUUID().toString().substring(0, 8),
                isMgr ? "u-mgr-01" : "u-cafe-01",
                isMgr ? "Trần Quản Lý" : "Nguyễn Barista",
                type,
                req.summary() != null && !req.summary().isBlank() ? req.summary() : type + " (" + req.startAt() + ")",
                req.reason().trim(),
                "PENDING",
                0L,
                Instant.now().toString()
        );
        requests.put(item.id(), item);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiEnvelope.ok(item, STUB_MODE));
    }

    @GetMapping("/requests/my")
    public ResponseEntity<ApiEnvelope<List<HrRequestDto>>> getMyRequests(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValidStubToken(authHeader)) {
            return unauthorized();
        }
        String uid = isManagerToken(authHeader) ? "u-mgr-01" : "u-cafe-01";
        List<HrRequestDto> list = requests.values().stream()
                .filter(r -> uid.equals(r.requesterId()))
                .toList();
        return ResponseEntity.ok(ApiEnvelope.ok(list, STUB_MODE));
    }

    @PostMapping("/requests/{id}/cancel")
    public ResponseEntity<ApiEnvelope<HrRequestDto>> cancelRequest(
            @PathVariable String id,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValidStubToken(authHeader)) {
            return unauthorized();
        }
        HrRequestDto existing = requests.get(id);
        if (existing == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiEnvelope.fail("REQUEST_NOT_FOUND", "Không tìm thấy đơn: " + id, false, Map.of(), STUB_MODE));
        }
        if (!"PENDING".equals(existing.status())) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiEnvelope.fail("CANNOT_CANCEL", "Chỉ có thể hủy đơn đang ở trạng thái chờ duyệt.", false, Map.of(), STUB_MODE));
        }
        HrRequestDto cancelled = new HrRequestDto(
                existing.id(),
                existing.requesterId(),
                existing.requesterName(),
                existing.requestType(),
                existing.summary(),
                existing.reason(),
                "CANCELLED",
                existing.version() + 1,
                existing.createdAt()
        );
        requests.put(id, cancelled);
        return ResponseEntity.ok(ApiEnvelope.ok(cancelled, STUB_MODE));
    }

    @GetMapping("/approvals/pending")
    public ResponseEntity<ApiEnvelope<List<HrRequestDto>>> getPendingApprovals(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValidStubToken(authHeader)) {
            return unauthorized();
        }
        if (!isManagerToken(authHeader)) {
            return forbidden("Chỉ MANAGER/OWNER mới được xem danh sách chờ duyệt.");
        }
        List<HrRequestDto> pending = requests.values().stream()
                .filter(r -> "PENDING".equals(r.status()))
                .toList();
        return ResponseEntity.ok(ApiEnvelope.ok(pending, STUB_MODE));
    }

    @PostMapping("/approvals/{id}/decision")
    public ResponseEntity<ApiEnvelope<HrRequestDto>> decideApproval(
            @PathVariable String id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody ApprovalDecisionRequest req
    ) {
        if (!isValidStubToken(authHeader)) {
            return unauthorized();
        }
        if (!isManagerToken(authHeader)) {
            return forbidden("Chỉ MANAGER/OWNER mới được phép duyệt hoặc từ chối đơn.");
        }
        HrRequestDto existing = requests.get(id);
        if (existing == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiEnvelope.fail("REQUEST_NOT_FOUND", "Không tìm thấy đơn: " + id, false, Map.of(), STUB_MODE));
        }
        if (!"PENDING".equals(existing.status())) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiEnvelope.fail("ALREADY_DECIDED", "Đơn đã được xử lý trước đó.", false, Map.of("status", existing.status()), STUB_MODE));
        }
        if (req == null || req.expectedVersion() != existing.version()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiEnvelope.fail("OPTIMISTIC_LOCK_CONFLICT", "Đơn vừa được người khác cập nhật, vui lòng tải lại.", false,
                            Map.of("expectedVersion", req != null ? req.expectedVersion() : -1, "currentVersion", existing.version()), STUB_MODE));
        }
        String decision = req.decision() != null ? req.decision().trim().toUpperCase(Locale.ROOT) : "";
        if (!"APPROVE".equals(decision) && !"REJECT".equals(decision)) {
            return ResponseEntity.badRequest()
                    .body(ApiEnvelope.fail("INVALID_DECISION", "Decision phải là APPROVE hoặc REJECT.", false, Map.of(), STUB_MODE));
        }

        String nextStatus = "APPROVE".equals(decision) ? "APPROVED" : "REJECTED";
        HrRequestDto updated = new HrRequestDto(
                existing.id(),
                existing.requesterId(),
                existing.requesterName(),
                existing.requestType(),
                existing.summary(),
                existing.reason(),
                nextStatus,
                existing.version() + 1,
                existing.createdAt()
        );
        requests.put(id, updated);
        auditLogActions.add("DECIDE_" + nextStatus + ":" + id);
        return ResponseEntity.ok(ApiEnvelope.ok(updated, STUB_MODE));
    }

    @PostMapping("/payroll/runs")
    public ResponseEntity<ApiEnvelope<PayrollRunData>> runPayroll(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody PayrollRunRequest req
    ) {
        if (!isValidStubToken(authHeader)) {
            return unauthorized();
        }
        if (!isManagerToken(authHeader)) {
            return forbidden("Chỉ MANAGER/OWNER/HR mới được chốt bảng lương.");
        }
        String runId = "pr-" + UUID.randomUUID().toString().substring(0, 8);
        auditLogActions.add("PAYROLL_RUN:" + runId);
        PayrollRunData data = new PayrollRunData(
                runId,
                req != null && req.periodStart() != null ? req.periodStart() : "2026-12-01",
                req != null && req.periodEnd() != null ? req.periodEnd() : "2026-12-31",
                2,
                "LOCKED"
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiEnvelope.ok(data, STUB_MODE));
    }

    @GetMapping("/payroll/my-timesheets")
    public ResponseEntity<ApiEnvelope<TimesheetDto>> getMyTimesheets(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValidStubToken(authHeader)) {
            return unauthorized();
        }
        if (isManagerToken(authHeader)) {
            // Công ty: MONTHLY_FIXED
            return ResponseEntity.ok(ApiEnvelope.ok(
                    new TimesheetDto("12/2026", "MONTHLY_FIXED", 22, 10560, 240, 0, 15), STUB_MODE));
        }
        // Quán Cafe Part-time: HOURLY_SHIFT (ca gãy + ca đêm)
        return ResponseEntity.ok(ApiEnvelope.ok(
                new TimesheetDto("12/2026", "HOURLY_SHIFT", 28, 6720, 0, 960, 0), STUB_MODE));
    }

    @GetMapping("/payroll/my-payslips")
    public ResponseEntity<ApiEnvelope<List<PayslipDto>>> getMyPayslips(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValidStubToken(authHeader)) {
            return unauthorized();
        }
        if (isManagerToken(authHeader)) {
            PayslipDto officeSlip = new PayslipDto(
                    "ps-office-202612",
                    "12/2026",
                    "MONTHLY_FIXED",
                    new BigDecimal("18000000"),
                    10560,
                    240,
                    0,
                    new BigDecimal("18613636"),
                    new BigDecimal("150000"),
                    new BigDecimal("18463636"),
                    "LOCKED"
            );
            return ResponseEntity.ok(ApiEnvelope.ok(List.of(officeSlip), STUB_MODE));
        }

        // Quán Cafe: 112 giờ thường * 30,000 + 16 giờ đêm * 30,000 * 0.30 phụ cấp
        PayslipDto cafeSlip = new PayslipDto(
                "ps-cafe-202612",
                "12/2026",
                "HOURLY_SHIFT",
                new BigDecimal("30000"),
                6720,
                0,
                960,
                new BigDecimal("3504000"),
                BigDecimal.ZERO,
                new BigDecimal("3504000"),
                "LOCKED"
        );
        return ResponseEntity.ok(ApiEnvelope.ok(List.of(cafeSlip), STUB_MODE));
    }

    private boolean isValidStubToken(String authHeader) {
        return authHeader != null && authHeader.startsWith("Bearer STUB_");
    }

    private boolean isManagerToken(String authHeader) {
        return authHeader != null && authHeader.startsWith("Bearer STUB_MGR_");
    }

    private <T> ResponseEntity<ApiEnvelope<T>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiEnvelope.fail("AUTH_TOKEN_EXPIRED", "Thiếu hoặc hết hạn JWT.", false, Map.of(), STUB_MODE));
    }

    private <T> ResponseEntity<ApiEnvelope<T>> forbidden(String msg) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiEnvelope.fail("FORBIDDEN", msg, false, Map.of(), STUB_MODE));
    }
}
