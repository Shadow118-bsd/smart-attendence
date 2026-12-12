package com.smartattendance.mobile.core.network;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Path;

import java.math.BigDecimal;
import java.util.List;

/**
 * Retrofit contract cho Slice 3 — khớp 100% docs/API_CONTRACTS.md và Backend Stub
 * (com.smartattendance.stub.Slice3StubController).
 */
public interface Slice3Api {

    class CorrectionRequest {
        public final String sessionId;
        public final String workShiftId, kind, evidenceId;
        public final String requestedCheckIn;
        public final String requestedCheckOut;
        public final String reason;

        public CorrectionRequest(
                String sessionId,
                String workShiftId,
                String kind,
                String evidenceId,
                String requestedCheckIn,
                String requestedCheckOut,
                String reason) {
            this.sessionId = sessionId;
            this.workShiftId = workShiftId;
            this.kind = kind;
            this.evidenceId = evidenceId;
            this.requestedCheckIn = requestedCheckIn;
            this.requestedCheckOut = requestedCheckOut;
            this.reason = reason;
        }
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

    @POST("attendance/corrections")
    Call<ApiEnvelope<HrRequestDto>> submitCorrection(
            @retrofit2.http.Header("Idempotency-Key") String key, @Body CorrectionRequest request);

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
