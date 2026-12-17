package com.smartattendance.mobile.core.network;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;

import java.util.List;

/**
 * Retrofit contract cho Slice 1 — khớp 100% docs/API_CONTRACTS.md và Backend modules
 * (identity_tenant & biometrics).
 */
public interface Slice1Api {

    class LoginRequest {
        public final String email;
        public final String password;
        public String devicePublicKey;

        public LoginRequest(String email, String password) {
            this.email = email;
            this.password = password;
        }
    }

    class RefreshRequest {
        public final String refreshToken;

        public RefreshRequest(String refreshToken) {
            this.refreshToken = refreshToken;
        }
    }

    class BranchLocationWifiRequest {
        public final double latitude;
        public final double longitude;
        public final int geofenceRadiusMeters;
        public final List<String> approvedBssids;

        public BranchLocationWifiRequest(
                double latitude,
                double longitude,
                int geofenceRadiusMeters,
                List<String> approvedBssids) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.geofenceRadiusMeters = geofenceRadiusMeters;
            this.approvedBssids = approvedBssids;
        }
    }

    class FaceEnrollRequest {
        public com.smartattendance.mobile.core.evidence.SignedFace face;

        public FaceEnrollRequest(com.smartattendance.mobile.core.evidence.SignedFace face) {
            this.face = face;
        }
    }

    class DeviceResetRequest {
        public final String reason;

        public DeviceResetRequest(String reason) {
            this.reason = reason;
        }
    }

    class UserDto {
        public String id;
        public String employeeCode;
        public String fullName;
        public String email;
        public String role;
        public String employmentType;
    }

    class BranchDto {
        public String id;
        public String name;
        public String address;
        public double latitude;
        public double longitude;
        public int geofenceRadiusMeters;
        public List<String> approvedBssids;
        public String branchType;
        public String closingTime;
        public Integer maxTempOutCount;
        public Integer maxTempOutMinutes;
    }

    class LoginData {
        public String accessToken;
        public String refreshToken;
        public UserDto user;
        public List<BranchDto> assignedBranches;
        public String orgType;
    }

    class RefreshData {
        public String accessToken;
        public String refreshToken;
    }

    class FaceEnrollData {
        public String faceProfileId;
        public boolean reenrollmentApproved;
        public String status;
        public String modelVersion;
    }

    @POST("auth/login")
    Call<ApiEnvelope<LoginData>> login(@Body LoginRequest request);

    @POST("auth/refresh")
    Call<ApiEnvelope<RefreshData>> refresh(@Body RefreshRequest request);

    @retrofit2.http.GET("branches")
    Call<ApiEnvelope<List<BranchDto>>> getAssignedBranches();

    @PUT("branches/{branchId}/location-wifi")
    Call<ApiEnvelope<BranchDto>> updateBranchLocationWifi(
            @Path("branchId") String branchId, @Body BranchLocationWifiRequest request);

    @retrofit2.http.GET("biometrics/status")
    Call<ApiEnvelope<FaceEnrollData>> faceStatus();

    @POST("biometrics/enroll")
    Call<ApiEnvelope<FaceEnrollData>> enrollFace(
            @retrofit2.http.Header("Idempotency-Key") String key, @Body FaceEnrollRequest request);

    // Implements: FR-002
    @POST("devices/reset-request")
    Call<ApiEnvelope<java.util.Map<String, Object>>> requestDeviceReset(
            @Body DeviceResetRequest request);
}
