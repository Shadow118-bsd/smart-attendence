package com.smartattendance.modules.requests_approvals.internal.application;

import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionPort;
import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.biometrics.contracts.BiometricReenrollmentPort;
import com.smartattendance.modules.identity_tenant.contracts.BranchSummaryDto;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.modules.identity_tenant.contracts.UserIdentityDto;
import com.smartattendance.modules.requests_approvals.internal.application.port.RequestApprovalStorePort;
import com.smartattendance.modules.requests_approvals.internal.domain.HrRequestDecisionPolicy;
import com.smartattendance.modules.requests_approvals.internal.domain.HrRequestModels.*;
import com.smartattendance.modules.requests_approvals.internal.presentation.RequestApprovalDtos.*;
import com.smartattendance.modules.scheduling.contracts.ShiftSchedulePort;
import com.smartattendance.shared.TimeOrderedUuid;
import com.smartattendance.shared.error.AppException;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * HR Request submission, cancellation, approval workflow with Optimistic Locking (BR-007),
 * Branch ABAC (BR-003), Evidence registration, and transactional M3 hooks.
 */
@Service
@Profile("!dev-stub")
public class RequestApprovalService {

    private final RequestApprovalStorePort store;
    private final TenantIdentityPort identityPort;
    private final ShiftSchedulePort shiftSchedulePort;
    private final AuditNotificationPort auditNotification;
    private final ObjectProvider<BiometricReenrollmentPort> biometricReenrollmentProvider;
    private final ObjectProvider<AttendanceCorrectionPort> attendanceCorrectionProvider;
    private final Clock clock;

    public RequestApprovalService(
            RequestApprovalStorePort store,
            TenantIdentityPort identityPort,
            ShiftSchedulePort shiftSchedulePort,
            AuditNotificationPort auditNotification,
            ObjectProvider<BiometricReenrollmentPort> biometricReenrollmentProvider,
            ObjectProvider<AttendanceCorrectionPort> attendanceCorrectionProvider,
            Clock clock
    ) {
        this.store = store;
        this.identityPort = identityPort;
        this.shiftSchedulePort = shiftSchedulePort;
        this.auditNotification = auditNotification;
        this.biometricReenrollmentProvider = biometricReenrollmentProvider;
        this.attendanceCorrectionProvider = attendanceCorrectionProvider;
        this.clock = clock;
    }

    @Transactional
    public HrRequestDto submitRequest(AuthenticatedPrincipal principal, SubmitRequestPayload req) {
        String requestType = HrRequestDecisionPolicy.normalizeUserRequestType(req.requestType());
        if (requestType == null) {
            throw AppException.badRequest(
                    "VALIDATION_ERROR",
                    "Loại đơn không hợp lệ (hỗ trợ LEAVE, OVERTIME, SHIFT_SWAP, CORRECTION, RESIGNATION, FACE_REENROLLMENT)."
            );
        }

        String summary = (req.summary() != null && !req.summary().isBlank())
                ? req.summary().trim()
                : defaultSummaryFor(requestType);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("summary", summary);
        payload.put("reason", req.reason().trim());
        if (req.startAt() != null && !req.startAt().isBlank()) payload.put("startAt", req.startAt().trim());
        if (req.endAt() != null && !req.endAt().isBlank()) payload.put("endAt", req.endAt().trim());
        if (req.workShiftId() != null) payload.put("workShiftId", req.workShiftId().toString());
        if (req.targetUserId() != null) payload.put("targetUserId", req.targetUserId().toString());
        if (req.shiftVersion() != null) payload.put("shiftVersion", req.shiftVersion());

        Instant now = Instant.now(clock);
        HrRequest saved = store.saveRequest(new HrRequest(
                TimeOrderedUuid.create(now),
                principal.tenantId(),
                principal.userId(),
                requestType,
                payload,
                "PENDING",
                0L,
                null,
                null,
                now
        ));

        UserIdentityDto requester = identityPort.findUserById(principal.tenantId(), principal.userId()).orElse(null);
        String requesterName = requester != null ? requester.fullName() : principal.email();

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "HR_REQUEST_SUBMITTED", "HR_REQUEST",
                saved.id().toString(), "SUCCESS", Map.of("requestType", saved.requestType())
        );

        UUID branchId = requester != null ? requester.defaultBranchId() : principal.defaultBranchId();
        if (branchId != null) {
            for (UserIdentityDto approver : identityPort.findActiveBranchApprovers(principal.tenantId(), branchId)) {
                if (!approver.id().equals(principal.userId())) {
                    auditNotification.sendNotification(
                            principal.tenantId(), approver.id(), "APPROVAL_PENDING",
                            "Đơn chờ duyệt mới",
                            requesterName + " đã gửi đơn " + summary + "."
                    );
                }
            }
        }

        return toDto(saved, requesterName);
    }

    @Transactional(readOnly = true)
    public List<HrRequestDto> getMyRequests(AuthenticatedPrincipal principal) {
        String myName = identityPort.findUserById(principal.tenantId(), principal.userId())
                .map(UserIdentityDto::fullName).orElse(principal.email());
        return store.findRequestsByUser(principal.tenantId(), principal.userId()).stream()
                .map(r -> toDto(r, myName))
                .toList();
    }

    @Transactional
    public HrRequestDto cancelMyRequest(AuthenticatedPrincipal principal, UUID requestId) {
        HrRequest existing = store.findRequestById(principal.tenantId(), requestId)
                .orElseThrow(() -> AppException.notFound("REQUEST_NOT_FOUND", "Không tìm thấy đơn từ."));
        if (!existing.userId().equals(principal.userId())) {
            throw AppException.forbidden("FORBIDDEN", "Bạn chỉ có thể hủy đơn từ do chính mình tạo.");
        }
        if (!HrRequestDecisionPolicy.isPending(existing.status())) {
            throw AppException.conflict("REQUEST_ALREADY_DECIDED", "Đơn từ đã được xử lý, không thể hủy.");
        }

        HrRequest cancelled = store.updateRequestStatusWithVersion(
                principal.tenantId(), requestId, "CANCELLED", existing.version()
        );
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "HR_REQUEST_CANCELLED", "HR_REQUEST",
                cancelled.id().toString(), "SUCCESS", Map.of("requestType", cancelled.requestType())
        );

        String myName = identityPort.findUserById(principal.tenantId(), principal.userId())
                .map(UserIdentityDto::fullName).orElse(principal.email());
        return toDto(cancelled, myName);
    }

    @Transactional(readOnly = true)
    public List<HrRequestDto> getPendingApprovals(AuthenticatedPrincipal principal, UUID branchIdFilter) {
        List<HrRequest> pending = store.findPendingRequestsByTenant(principal.tenantId());
        if (pending.isEmpty()) return List.of();

        Set<UUID> requesterIds = pending.stream().map(HrRequest::userId).collect(Collectors.toSet());
        Map<UUID, UserIdentityDto> usersById = identityPort.findUsersByIds(principal.tenantId(), requesterIds);

        boolean isAccountant = "ACCOUNTANT".equalsIgnoreCase(principal.role());
        return pending.stream()
                .filter(r -> {
                    if (isAccountant && !"LOCKED_PERIOD_ADJUSTMENT".equalsIgnoreCase(r.requestType())) {
                        return false;
                    }
                    UserIdentityDto requester = usersById.get(r.userId());
                    UUID reqBranch = requester != null ? requester.defaultBranchId() : null;
                    if (branchIdFilter != null && !branchIdFilter.equals(reqBranch)) {
                        return false;
                    }
                    if (principal.isTenantWide()) return true;
                    return reqBranch != null && reqBranch.equals(principal.defaultBranchId());
                })
                .map(r -> {
                    UserIdentityDto requester = usersById.get(r.userId());
                    return toDto(r, requester != null ? requester.fullName() : "Nhân sự");
                })
                .toList();
    }

    @Transactional
    public HrRequestDto decideRequest(
            AuthenticatedPrincipal principal,
            UUID requestId,
            ApprovalDecisionRequest req
    ) {
        String normalizedDecision = HrRequestDecisionPolicy.normalizeDecision(req.decision());
        if (normalizedDecision == null) {
            throw AppException.badRequest("VALIDATION_ERROR", "Quyết định duyệt phải là APPROVE hoặc REJECT.");
        }

        HrRequest existing = store.findRequestById(principal.tenantId(), requestId)
                .orElseThrow(() -> AppException.notFound("REQUEST_NOT_FOUND", "Không tìm thấy đơn từ."));

        if (HrRequestDecisionPolicy.isSelfApproval(existing.userId(), principal.userId())) {
            throw AppException.forbidden("FORBIDDEN", "Không thể tự phê duyệt đơn từ của chính mình.");
        }
        if ("ACCOUNTANT".equalsIgnoreCase(principal.role())
                && !"LOCKED_PERIOD_ADJUSTMENT".equalsIgnoreCase(existing.requestType())) {
            throw AppException.forbidden("FORBIDDEN", "Kế toán chỉ có quyền thẩm định đơn Điều chỉnh công kỳ đã khóa (LOCKED_PERIOD_ADJUSTMENT).");
        }

        UserIdentityDto requester = identityPort.findUserById(principal.tenantId(), existing.userId()).orElse(null);
        UUID reqBranchId = requester != null ? requester.defaultBranchId() : null;
        if (!principal.isTenantWide()
                && (reqBranchId == null || !reqBranchId.equals(principal.defaultBranchId()))) {
            throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn chỉ có quyền duyệt đơn cho nhân sự thuộc chi nhánh mình phụ trách.");
        }

        if (!HrRequestDecisionPolicy.matchesExpectedVersion(existing.version(), req.expectedVersion())) {
            throw AppException.conflict("VERSION_CONFLICT", "Đơn từ vừa được người khác xử lý. Vui lòng tải lại.");
        }
        if (!HrRequestDecisionPolicy.isPending(existing.status())) {
            throw AppException.conflict("REQUEST_ALREADY_DECIDED", "Đơn từ này đã được xử lý trước đó.");
        }

        String comment = req.comment() != null ? req.comment().trim() : "";
        boolean approved = "APPROVED".equals(normalizedDecision);
        boolean isManualTimeAdjustment = isManualTimeAdjustmentType(existing.requestType());
        if (approved && isManualTimeAdjustment && comment.isBlank()) {
            throw AppException.badRequest(
                    "REASON_REQUIRED",
                    "Bắt buộc nhập lý do xác nhận khi duyệt điều chỉnh giờ chấm công thủ công."
            );
        }

        HrRequest updated = store.updateRequestStatusWithVersion(
                principal.tenantId(), requestId, normalizedDecision, req.expectedVersion()
        );

        Instant now = Instant.now(clock);
        UUID approvalLogId = TimeOrderedUuid.create(now);
        store.saveApprovalLog(new ApprovalLog(
                approvalLogId, principal.tenantId(), updated.id(), principal.userId(),
                normalizedDecision, comment, now
        ));

        triggerDownstreamHooks(principal, updated, approvalLogId, approved, comment);

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "HR_REQUEST_" + normalizedDecision, "HR_REQUEST",
                updated.id().toString(), "SUCCESS",
                Map.of("requestType", updated.requestType(), "requesterId", updated.userId().toString(),
                        "version", updated.version(), "comment", comment)
        );

        if (approved && isManualTimeAdjustment) {
            notifyCrossCheckOnManualAdjustment(principal, updated, requester, comment);
        }

        auditNotification.sendNotification(
                principal.tenantId(), updated.userId(), "APPROVAL_RESULT",
                approved ? "Đơn từ đã được duyệt" : "Đơn từ bị từ chối",
                "Đơn " + extractSummary(updated) + (approved ? " đã được phê duyệt." : " đã bị từ chối.")
                        + (comment.isBlank() ? "" : " Ghi chú: " + comment)
        );

        return toDto(updated, requester != null ? requester.fullName() : "Nhân sự");
    }

    @Transactional(readOnly = true)
    public List<ManualAdjustmentAuditDto> listManualAdjustments(AuthenticatedPrincipal principal, UUID branchIdFilter) {
        List<HrRequest> approved = store.findApprovedByTypes(
                principal.tenantId(),
                List.of("CORRECTION", "LATE_CHECKOUT_REVIEW", "LOCKED_PERIOD_ADJUSTMENT")
        );
        if (approved.isEmpty()) return List.of();

        List<UUID> reqIds = approved.stream().map(HrRequest::id).toList();
        Map<UUID, ApprovalLog> latestLogByReq = new LinkedHashMap<>();
        for (ApprovalLog log : store.findApprovalLogsByRequestIds(principal.tenantId(), reqIds)) {
            latestLogByReq.putIfAbsent(log.requestId(), log);
        }

        Set<UUID> userIds = approved.stream().map(HrRequest::userId).collect(Collectors.toSet());
        for (ApprovalLog log : latestLogByReq.values()) {
            userIds.add(log.approverId());
        }
        Map<UUID, UserIdentityDto> users = identityPort.findUsersByIds(principal.tenantId(), userIds);
        Map<UUID, String> branchNames = identityPort.findBranchesByTenant(principal.tenantId()).stream()
                .collect(Collectors.toMap(BranchSummaryDto::id, BranchSummaryDto::name, (a, b) -> a));

        return approved.stream()
                .filter(r -> {
                    UserIdentityDto emp = users.get(r.userId());
                    UUID empBranch = emp != null ? emp.defaultBranchId() : null;
                    if (branchIdFilter != null && !branchIdFilter.equals(empBranch)) return false;
                    if (principal.isTenantWide()) return true;
                    return empBranch != null && empBranch.equals(principal.defaultBranchId());
                })
                .map(r -> {
                    UserIdentityDto emp = users.get(r.userId());
                    ApprovalLog log = latestLogByReq.get(r.id());
                    UserIdentityDto approver = log != null ? users.get(log.approverId()) : null;
                    UUID empBranchId = emp != null ? emp.defaultBranchId() : null;
                    String startAt = r.payload() != null && r.payload().get("startAt") != null
                            ? String.valueOf(r.payload().get("startAt")) : "";
                    String endAt = r.payload() != null && r.payload().get("endAt") != null
                            ? String.valueOf(r.payload().get("endAt")) : "";
                    String range = (!startAt.isBlank() || !endAt.isBlank()) ? (startAt + " -> " + endAt) : extractSummary(r);
                    String ccStatus = extractPayloadString(r, "crossCheckStatus", "UNREVIEWED");
                    String ccNote = extractPayloadString(r, "crossCheckNote", "");
                    String ccByName = extractPayloadString(r, "crossCheckByName", "");
                    String ccAt = extractPayloadString(r, "crossCheckAt", "");
                    return new ManualAdjustmentAuditDto(
                            r.id().toString(),
                            r.requestType(),
                            r.userId().toString(),
                            emp != null ? emp.displayNameWithTitle() : "Nhân sự",
                            empBranchId != null ? empBranchId.toString() : null,
                            empBranchId != null ? branchNames.getOrDefault(empBranchId, "") : "",
                            extractSummary(r),
                            extractReason(r),
                            log != null ? log.approverId().toString() : null,
                            approver != null ? approver.displayNameWithTitle() : "Quản lý",
                            log != null && log.comment() != null ? log.comment() : "",
                            range,
                            log != null && log.decidedAt() != null ? log.decidedAt().toString() : r.createdAt().toString(),
                            ccStatus,
                            ccNote,
                            ccByName,
                            ccAt
                    );
                })
                .toList();
    }

    @Transactional
    public ManualAdjustmentAuditDto reviewManualAdjustment(
            AuthenticatedPrincipal principal,
            UUID requestId,
            ReviewManualAdjustmentRequest req
    ) {
        if (!principal.hasAnyRole("OWNER", "ACCOUNTANT")) {
            throw AppException.forbidden("FORBIDDEN", "Chỉ Kế toán hoặc Chủ hệ thống mới có quyền đối soát sửa công thủ công.");
        }
        String normalized = req.status() == null ? "" : req.status().trim().toUpperCase(java.util.Locale.ROOT);
        if (!"VERIFIED".equals(normalized) && !"FLAGGED".equals(normalized)) {
            throw AppException.badRequest("VALIDATION_ERROR", "Trạng thái đối soát phải là VERIFIED hoặc FLAGGED.");
        }
        String note = req.note() == null ? "" : req.note().trim();
        if ("FLAGGED".equals(normalized) && note.isBlank()) {
            throw AppException.badRequest("REASON_REQUIRED", "Bắt buộc nhập lý do khi gắn cờ nghi vấn sửa công thủ công.");
        }

        HrRequest existing = store.findRequestById(principal.tenantId(), requestId)
                .orElseThrow(() -> AppException.notFound("REQUEST_NOT_FOUND", "Không tìm thấy bản ghi điều chỉnh công."));
        if (!"APPROVED".equalsIgnoreCase(existing.status()) || !isManualTimeAdjustmentType(existing.requestType())) {
            throw AppException.badRequest("VALIDATION_ERROR", "Chỉ có thể đối soát các đơn điều chỉnh công đã được phê duyệt.");
        }

        UserIdentityDto reviewer = identityPort.findUserById(principal.tenantId(), principal.userId()).orElse(null);
        String reviewerName = reviewer != null ? reviewer.displayNameWithTitle() : principal.email();
        Instant now = Instant.now(clock);

        Map<String, Object> nextPayload = new LinkedHashMap<>();
        if (existing.payload() != null) {
            nextPayload.putAll(existing.payload());
        }
        nextPayload.put("crossCheckStatus", normalized);
        nextPayload.put("crossCheckNote", note);
        nextPayload.put("crossCheckById", principal.userId().toString());
        nextPayload.put("crossCheckByName", reviewerName);
        nextPayload.put("crossCheckAt", now.toString());

        HrRequest saved = store.updateRequestPayload(principal.tenantId(), requestId, nextPayload);

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(),
                "FLAGGED".equals(normalized) ? "MANUAL_ADJUSTMENT_FLAGGED" : "MANUAL_ADJUSTMENT_VERIFIED",
                "HR_REQUEST", saved.id().toString(), "SUCCESS",
                Map.of("crossCheckStatus", normalized, "note", note, "requestType", saved.requestType())
        );

        List<ApprovalLog> logs = store.findApprovalLogsByRequestIds(principal.tenantId(), List.of(saved.id()));
        ApprovalLog latestLog = logs.isEmpty() ? null : logs.get(0);
        if ("FLAGGED".equals(normalized)) {
            for (UserIdentityDto owner : identityPort.findActiveUsersByRoles(principal.tenantId(), List.of("OWNER"))) {
                if (!owner.id().equals(principal.userId())) {
                    auditNotification.sendNotification(
                            principal.tenantId(), owner.id(), "MANUAL_ADJUSTMENT_FLAGGED",
                            "Kế toán gắn cờ nghi vấn sửa công",
                            reviewerName + " gắn cờ nghi vấn điều chỉnh công (" + extractSummary(saved) + "). Ghi chú: " + note
                    );
                }
            }
            if (latestLog != null && !latestLog.approverId().equals(principal.userId())) {
                auditNotification.sendNotification(
                        principal.tenantId(), latestLog.approverId(), "MANUAL_ADJUSTMENT_FLAGGED",
                        "Yêu cầu giải trình lại việc sửa công thủ công",
                        reviewerName + " yêu cầu làm rõ lý do duyệt sửa công (" + extractSummary(saved) + "). Ghi chú: " + note
                );
            }
        }

        UserIdentityDto emp = identityPort.findUserById(principal.tenantId(), saved.userId()).orElse(null);
        UserIdentityDto approver = latestLog != null
                ? identityPort.findUserById(principal.tenantId(), latestLog.approverId()).orElse(null)
                : null;
        UUID empBranchId = emp != null ? emp.defaultBranchId() : null;
        String branchName = empBranchId == null ? ""
                : identityPort.findBranchById(principal.tenantId(), empBranchId).map(BranchSummaryDto::name).orElse("");
        String startAt = extractPayloadString(saved, "startAt", "");
        String endAt = extractPayloadString(saved, "endAt", "");
        String range = (!startAt.isBlank() || !endAt.isBlank()) ? (startAt + " -> " + endAt) : extractSummary(saved);
        return new ManualAdjustmentAuditDto(
                saved.id().toString(),
                saved.requestType(),
                saved.userId().toString(),
                emp != null ? emp.displayNameWithTitle() : "Nhân sự",
                empBranchId != null ? empBranchId.toString() : null,
                branchName,
                extractSummary(saved),
                extractReason(saved),
                latestLog != null ? latestLog.approverId().toString() : null,
                approver != null ? approver.displayNameWithTitle() : "Quản lý",
                latestLog != null && latestLog.comment() != null ? latestLog.comment() : "",
                range,
                latestLog != null && latestLog.decidedAt() != null ? latestLog.decidedAt().toString() : saved.createdAt().toString(),
                normalized,
                note,
                reviewerName,
                now.toString()
        );
    }

    private String extractPayloadString(HrRequest r, String key, String fallback) {
        if (r.payload() == null || r.payload().get(key) == null) return fallback;
        String s = String.valueOf(r.payload().get(key)).trim();
        return s.isEmpty() ? fallback : s;
    }

    private boolean isManualTimeAdjustmentType(String requestType) {
        return "CORRECTION".equalsIgnoreCase(requestType)
                || "LATE_CHECKOUT_REVIEW".equalsIgnoreCase(requestType)
                || "LOCKED_PERIOD_ADJUSTMENT".equalsIgnoreCase(requestType);
    }

    private void notifyCrossCheckOnManualAdjustment(
            AuthenticatedPrincipal approverPrincipal,
            HrRequest updated,
            UserIdentityDto employee,
            String comment
    ) {
        UserIdentityDto approver = identityPort.findUserById(approverPrincipal.tenantId(), approverPrincipal.userId()).orElse(null);
        String approverLabel = approver != null ? approver.displayNameWithTitle() : approverPrincipal.email();
        String empLabel = employee != null ? employee.displayNameWithTitle() : "Nhân sự";

        auditNotification.recordAudit(
                approverPrincipal.tenantId(), approverPrincipal.userId(),
                "MANUAL_TIME_ADJUSTMENT_CROSSCHECK", "HR_REQUEST", updated.id().toString(), "SUCCESS",
                Map.of("employee", empLabel, "approver", approverLabel, "reason", comment, "requestType", updated.requestType())
        );

        List<UserIdentityDto> reviewers = identityPort.findActiveUsersByRoles(
                approverPrincipal.tenantId(), List.of("ACCOUNTANT", "OWNER")
        );
        for (UserIdentityDto reviewer : reviewers) {
            if (!reviewer.id().equals(approverPrincipal.userId())) {
                auditNotification.sendDeduplicatedNotification(
                        approverPrincipal.tenantId(), reviewer.id(), "MANUAL_TIME_ADJUSTMENT_ALERT",
                        "Cảnh báo sửa giờ chấm công thủ công",
                        approverLabel + " vừa duyệt điều chỉnh giờ cho " + empLabel + ". Lý do: " + comment,
                        updated.id().toString(),
                        "MANUAL_ADJ:" + updated.id() + ":" + reviewer.id()
                );
            }
        }
    }

    @Transactional
    public EvidenceAttachmentDto registerEvidence(AuthenticatedPrincipal principal, RegisterEvidenceRequest req) {
        String mediaType = HrRequestDecisionPolicy.normalizeEvidenceMediaType(req.mediaType());
        if (mediaType == null) {
            throw AppException.badRequest("VALIDATION_ERROR", "Loại tệp bằng chứng phải là PHOTO hoặc DOCUMENT.");
        }
        Instant now = Instant.now(clock);
        EvidenceAttachment saved = store.saveEvidence(new EvidenceAttachment(
                TimeOrderedUuid.create(now),
                principal.tenantId(),
                principal.userId(),
                mediaType,
                req.fileName().trim(),
                now
        ));
        return new EvidenceAttachmentDto(
                saved.id().toString(), saved.mediaType(), saved.fileName(), saved.createdAt().toString()
        );
    }

    private void triggerDownstreamHooks(
            AuthenticatedPrincipal principal,
            HrRequest updated,
            UUID approvalLogId,
            boolean approved,
            String comment
    ) {
        if (approved && "FACE_REENROLLMENT".equals(updated.requestType())) {
            BiometricReenrollmentPort biometricPort = biometricReenrollmentProvider.getIfAvailable();
            if (biometricPort != null) {
                biometricPort.approve(principal.tenantId(), updated.userId(), principal.userId(), approvalLogId);
            }
        } else if ("CORRECTION".equals(updated.requestType()) && updated.externalRefId() != null) {
            AttendanceCorrectionPort correctionPort = attendanceCorrectionProvider.getIfAvailable();
            if (correctionPort != null) {
                long corrVersion = parseLongOrDefault(updated.payload().get("correctionVersion"), 0L);
                correctionPort.decide(
                        principal.tenantId(), updated.externalRefId(), principal.userId(),
                        corrVersion, approved, comment.isBlank() ? null : comment
                );
            }
        } else if ("SHIFT_SWAP".equals(updated.requestType())) {
            if (approved) {
                UUID workShiftId = parseUuidOrNull(updated.payload().get("workShiftId"));
                UUID targetUserId = parseUuidOrNull(updated.payload().get("targetUserId"));
                if (workShiftId != null && targetUserId != null) {
                    long shiftVersion = parseLongOrDefault(updated.payload().get("shiftVersion"), 0L);
                    shiftSchedulePort.reassignShift(principal.tenantId(), workShiftId, targetUserId, shiftVersion);
                }
            }
            if (updated.externalRefId() != null) {
                shiftSchedulePort.markSwapStatus(
                        principal.tenantId(), updated.externalRefId(), approved ? "APPROVED" : "REJECTED"
                );
            }
        }
    }

    private HrRequestDto toDto(HrRequest r, String requesterName) {
        return new HrRequestDto(
                r.id().toString(),
                r.userId().toString(),
                requesterName,
                r.requestType(),
                extractSummary(r),
                extractReason(r),
                r.status(),
                r.version(),
                r.createdAt().toString()
        );
    }

    private String extractSummary(HrRequest r) {
        Object val = r.payload() != null ? r.payload().get("summary") : null;
        return (val != null && !String.valueOf(val).isBlank())
                ? String.valueOf(val)
                : defaultSummaryFor(r.requestType());
    }

    private String extractReason(HrRequest r) {
        Object val = r.payload() != null ? r.payload().get("reason") : null;
        return val != null ? String.valueOf(val) : "";
    }

    private String defaultSummaryFor(String requestType) {
        return switch (requestType) {
            case "LEAVE" -> "Đơn xin nghỉ phép";
            case "OVERTIME" -> "Đơn đăng ký tăng ca";
            case "SHIFT_SWAP" -> "Đơn đề nghị đổi ca";
            case "CORRECTION" -> "Đơn giải trình chấm công";
            case "RESIGNATION" -> "Đơn xin nghỉ việc";
            case "FACE_REENROLLMENT" -> "Yêu cầu đăng ký lại khuôn mặt";
            case "LATE_CHECKOUT_REVIEW" -> "Xem xét giờ ra ca trễ hạn";
            case "LOCKED_PERIOD_ADJUSTMENT" -> "Điều chỉnh công kỳ đã khóa";
            default -> "Đơn từ nội bộ";
        };
    }

    private UUID parseUuidOrNull(Object raw) {
        if (raw == null) return null;
        try {
            return UUID.fromString(String.valueOf(raw).trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private long parseLongOrDefault(Object raw, long fallback) {
        if (raw instanceof Number n) return n.longValue();
        if (raw == null) return fallback;
        try {
            return Long.parseLong(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
