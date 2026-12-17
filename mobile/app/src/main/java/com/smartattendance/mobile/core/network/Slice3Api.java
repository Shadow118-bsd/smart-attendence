package com.smartattendance.mobile.core.network;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Path;

import java.math.BigDecimal;
import java.util.List;

/**
 * Retrofit contract cho Slice 3 — khớp 100% docs/API_CONTRACTS.md và Backend thật
 * (attendance, requests_approvals & payroll).
 */
public interface Slice3Api {

    class CorrectionRequest {
        public final String sessionId;
        public final String workShiftId, kind, evidenceId;
        public final String requestedCheckIn;
        public final String requestedCheckOut;
        public final String reason;
        public final List<String> additionalEvidenceIds;
        public final String lateSubmissionReason;

        public CorrectionRequest(
                String sessionId,
                String workShiftId,
                String kind,
                String evidenceId,
                String requestedCheckIn,
                String requestedCheckOut,
                String reason) {
            this(
                    sessionId,
                    workShiftId,
                    kind,
                    evidenceId,
                    requestedCheckIn,
                    requestedCheckOut,
                    reason,
                    null,
                    null);
        }

        public CorrectionRequest(
                String sessionId,
                String workShiftId,
                String kind,
                String evidenceId,
                String requestedCheckIn,
                String requestedCheckOut,
                String reason,
                List<String> additionalEvidenceIds,
                String lateSubmissionReason) {
            this.sessionId = sessionId;
            this.workShiftId = workShiftId;
            this.kind = kind;
            this.evidenceId = evidenceId;
            this.requestedCheckIn = requestedCheckIn;
            this.requestedCheckOut = requestedCheckOut;
            this.reason = reason;
            this.additionalEvidenceIds = additionalEvidenceIds;
            this.lateSubmissionReason = lateSubmissionReason;
        }
    }

    class CorrectionSubmissionDto {
        public String correctionId;
        public String status;
    }

    class CorrectionReviewDto {
        public String id;
        public String shift;
        public String status;
        public long version;
        public boolean supplementRequested;
        public String recordedCheckIn;
        public String recordedCheckOut;
        public String proposedCheckIn;
        public String proposedCheckOut;
        public String reason;
        public String lateSubmissionReason;
        public List<String> evidenceIds;
        public String notificationVisibleAt;
        public String submittedAt;
        public String decisionReason;
    }

    class CorrectionSupplementRequest {
        public final long expectedVersion;
        public final String checkIn;
        public final String checkOut;

        public CorrectionSupplementRequest(long expectedVersion, String checkIn, String checkOut) {
            this.expectedVersion = expectedVersion;
            this.checkIn = checkIn;
            this.checkOut = checkOut;
        }
    }

    class RegisterEvidenceRequest {
        public final String mediaType;
        public final String fileName;

        public RegisterEvidenceRequest(String mediaType, String fileName) {
            this.mediaType = mediaType;
            this.fileName = fileName;
        }
    }

    class EvidenceAttachmentDto {
        public String id;
        public String mediaType;
        public String fileName;
        public String createdAt;
    }

    class SubmitRequest {
        public final String requestType;
        public final String summary;
        public final String startAt;
        public final String endAt;
        public final String reason;

        public SubmitRequest(
                String requestType, String summary, String startAt, String endAt, String reason) {
            this.requestType = requestType;
            this.summary = summary;
            this.startAt = startAt;
            this.endAt = endAt;
            this.reason = reason;
        }
    }

    class ApprovalDecisionRequest {
        public final String decision;
        public final long expectedVersion;
        public final String comment;

        public ApprovalDecisionRequest(String decision, long expectedVersion, String comment) {
            this.decision = decision;
            this.expectedVersion = expectedVersion;
            this.comment = comment;
        }
    }

    class HrRequestDto {
        public String id;
        public String requesterId;
        public String requesterName;
        public String requestType;
        public String summary;
        public String reason;
        public String status;
        public long version;
        public String createdAt;
    }

    class TimesheetDto {
        public String periodLabel;
        public String employmentType;
        public int totalShifts;
        public int regularMinutes;
        public int otMinutes;
        public int nightMinutes;
        public int lateMinutes;
    }

    class PayslipDto {
        public String id;
        public String periodLabel;
        public String employmentType;
        public BigDecimal baseRateOrSalary;
        public int regularMinutes;
        public int otMinutes;
        public int nightMinutes;
        public BigDecimal grossAmount;
        public BigDecimal deductionAmount;
        public BigDecimal netAmount;
        public String status;
    }

    // Implements: FR-005
    @POST("evidence")
    Call<ApiEnvelope<EvidenceAttachmentDto>> registerEvidence(
            @Body RegisterEvidenceRequest request);

    @POST("attendance/corrections")
    Call<ApiEnvelope<CorrectionSubmissionDto>> submitCorrection(
            @retrofit2.http.Header("Idempotency-Key") String key, @Body CorrectionRequest request);

    @GET("attendance/corrections/{id}")
    Call<ApiEnvelope<CorrectionReviewDto>> getCorrectionDetail(@Path("id") String id);

    @POST("attendance/corrections/{id}/supplement")
    Call<ApiEnvelope<Void>> supplementCorrection(
            @Path("id") String id, @Body CorrectionSupplementRequest request);

    @POST("requests")
    Call<ApiEnvelope<HrRequestDto>> submitRequest(@Body SubmitRequest request);

    @GET("requests/my")
    Call<ApiEnvelope<List<HrRequestDto>>> getMyRequests();

    @POST("requests/{id}/cancel")
    Call<ApiEnvelope<HrRequestDto>> cancelRequest(@Path("id") String id);

    @GET("approvals/pending")
    Call<ApiEnvelope<List<HrRequestDto>>> getPendingApprovals();

    @POST("approvals/{id}/decision")
    Call<ApiEnvelope<HrRequestDto>> decideApproval(
            @Path("id") String id, @Body ApprovalDecisionRequest request);

    @GET("payroll/my-timesheets")
    Call<ApiEnvelope<TimesheetDto>> getMyTimesheets();

    @GET("payroll/my-payslips")
    Call<ApiEnvelope<List<PayslipDto>>> getMyPayslips();
}
