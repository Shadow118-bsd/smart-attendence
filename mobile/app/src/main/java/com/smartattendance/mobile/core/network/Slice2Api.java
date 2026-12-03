package com.smartattendance.mobile.core.network;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;

/**
 * Retrofit contract cho Slice 2 — khớp 100% docs/API_CONTRACTS.md
 * và Backend Stub (com.smartattendance.stub.Slice2StubController).
 */
public interface Slice2Api {

    class WorkShiftDto {
        public String id;
        public String branchId;
        public String title;
        public String scheduledStartAt;
        public String scheduledEndAt;
        public boolean crossesMidnight;
        public String breakPolicy;
        public boolean heartbeatEnabled;
        public String status;
    }

    class CheckInRequest {
        public final String eventId;
        public final String clientSessionId;
        public final String workShiftId;
        public final String branchId;
        public final String clientTimestamp;
        public final boolean mockLocation;
        public final boolean livenessPassed;
        public final double faceScore;

        public CheckInRequest(String eventId, String clientSessionId, String workShiftId, String branchId,
                              String clientTimestamp, boolean mockLocation, boolean livenessPassed, double faceScore) {
            this.eventId = eventId;
            this.clientSessionId = clientSessionId;
            this.workShiftId = workShiftId;
            this.branchId = branchId;
            this.clientTimestamp = clientTimestamp;
            this.mockLocation = mockLocation;
            this.livenessPassed = livenessPassed;
            this.faceScore = faceScore;
        }
    }

    class SessionActionRequest {
        public final String eventId;
        public final String sessionId;
        public final String clientSessionId;
        public final String clientTimestamp;
        public final String reason;

        public SessionActionRequest(String eventId, String sessionId, String clientSessionId, String clientTimestamp, String reason) {
            this.eventId = eventId;
            this.sessionId = sessionId;
            this.clientSessionId = clientSessionId;
            this.clientTimestamp = clientTimestamp;
            this.reason = reason;
        }
    }

    class HeartbeatRequest {
        public final String eventId;
        public final String sessionId;
        public final String clientSessionId;
        public final String clientTimestamp;
        public final boolean insideBranchGeofence;

        public HeartbeatRequest(String eventId, String sessionId, String clientSessionId, String clientTimestamp, boolean insideBranchGeofence) {
            this.eventId = eventId;
            this.sessionId = sessionId;
            this.clientSessionId = clientSessionId;
            this.clientTimestamp = clientTimestamp;
            this.insideBranchGeofence = insideBranchGeofence;
        }
    }

    class CheckInData {
        public String sessionId;
        public String clientSessionId;
        public String status;
        public String breakPolicy;
        public boolean idempotentReplay;
    }

    class SessionStatusData {
        public String sessionId;
        public String status;
        public String message;
    }

    @GET("shifts/my-upcoming")
    Call<ApiEnvelope<List<WorkShiftDto>>> getMyUpcomingShifts();

    @POST("attendance/check-in")
    Call<ApiEnvelope<CheckInData>> checkIn(@Body CheckInRequest request);

    @POST("attendance/check-out")
    Call<ApiEnvelope<SessionStatusData>> checkOut(@Body SessionActionRequest request);

    @POST("attendance/break/start")
    Call<ApiEnvelope<SessionStatusData>> startBreak(@Body SessionActionRequest request);

    @POST("attendance/break/end")
    Call<ApiEnvelope<SessionStatusData>> endBreak(@Body SessionActionRequest request);

    @POST("attendance/temp-out")
    Call<ApiEnvelope<SessionStatusData>> tempOut(@Body SessionActionRequest request);

    @POST("attendance/temp-in")
    Call<ApiEnvelope<SessionStatusData>> tempIn(@Body SessionActionRequest request);

    @POST("attendance/heartbeat")
    Call<ApiEnvelope<SessionStatusData>> heartbeat(@Body HeartbeatRequest request);
}
