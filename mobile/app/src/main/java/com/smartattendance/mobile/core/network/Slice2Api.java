package com.smartattendance.mobile.core.network;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;

import java.util.List;

/**
 * Retrofit contract cho Slice 2 — khớp 100% docs/API_CONTRACTS.md và Backend thật
 * (scheduling & attendance).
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
        public com.smartattendance.mobile.core.evidence.SignedFace face;
        public Gps location;
        public Wifi wifi;

        public CheckInRequest(
                String eventId,
                String clientSessionId,
                String workShiftId,
                String branchId,
                String clientTimestamp) {
            this.eventId = eventId;
            this.clientSessionId = clientSessionId;
            this.workShiftId = workShiftId;
            this.branchId = branchId;
            this.clientTimestamp = clientTimestamp;
        }
    }

    class Gps {
        public final double latitude, longitude;
        public final boolean isMock;

        public Gps(double latitude, double longitude, boolean isMock) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.isMock = isMock;
        }
    }

    class Wifi {
        public final String bssid;

        public Wifi(String bssid) {
            this.bssid = bssid;
        }
    }

    class SessionActionRequest {
        public com.smartattendance.mobile.core.evidence.SignedFace face;
        public Gps location;
        public Wifi wifi;
        public final String eventId;
        public final String sessionId;
        public final String clientSessionId;
        public final String clientTimestamp;
        public final String reason;

        public SessionActionRequest(
                String eventId,
                String sessionId,
                String clientSessionId,
                String clientTimestamp,
                String reason) {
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

        public HeartbeatRequest(
                String eventId,
                String sessionId,
                String clientSessionId,
                String clientTimestamp,
                boolean insideBranchGeofence) {
            this.eventId = eventId;
            this.sessionId = sessionId;
            this.clientSessionId = clientSessionId;
            this.clientTimestamp = clientTimestamp;
            this.insideBranchGeofence = insideBranchGeofence;
        }
    }

    class ActiveSession {
        public String sessionId, clientSessionId, branchId, status, breakPolicy, checkInAt;
        public boolean heartbeatEnabled;
        public Integer maxTempOutCount;
        public com.smartattendance.mobile.core.monitoring.ShiftClock timing;
    }

    @GET("attendance/active-session")
    Call<ApiEnvelope<ActiveSession>> activeSession();

    class CheckInData {
        public String sessionId;
        public String clientSessionId;
        public String status;
        public String breakPolicy;
        public boolean idempotentReplay;
    }

    class SessionStatusData {
        public String clientSessionId;
        public String outcome;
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
