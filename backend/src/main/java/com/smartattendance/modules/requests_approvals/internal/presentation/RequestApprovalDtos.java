package com.smartattendance.modules.requests_approvals.internal.presentation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public final class RequestApprovalDtos {

    private RequestApprovalDtos() {}

    public record SubmitRequestPayload(
            @NotBlank String requestType,
            @Size(max = 200) String summary,
            String startAt,
            String endAt,
            @NotBlank @Size(max = 1000) String reason,
            UUID workShiftId,
            UUID targetUserId,
            Long shiftVersion
    ) {}

    public record ApprovalDecisionRequest(
            @NotBlank String decision,
            long expectedVersion,
            @Size(max = 500) String comment
    ) {}

    public record RegisterEvidenceRequest(
            @NotBlank String mediaType,
            @NotBlank @Size(max = 200) String fileName
    ) {}

    public record EvidenceAttachmentDto(
            String id,
            String mediaType,
            String fileName,
            String createdAt
    ) {}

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

    public record ReviewManualAdjustmentRequest(
            @NotBlank String status,
            @Size(max = 500) String note
    ) {}

    public record ManualAdjustmentAuditDto(
            String requestId,
            String requestType,
            String employeeId,
            String employeeDisplay,
            String branchId,
            String branchName,
            String summary,
            String employeeReason,
            String approverId,
            String approverName,
            String approverComment,
            String adjustedTimeRange,
            String decidedAt,
            String crossCheckStatus,
            String crossCheckNote,
            String crossCheckByName,
            String crossCheckAt
    ) {}
}
