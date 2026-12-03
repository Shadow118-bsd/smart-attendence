package com.smartattendance.mobile.core.network;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;

/**
 * Retrofit contract cho Slice 1 — khớp 100% docs/API_CONTRACTS.md
 * và Backend Stub (com.smartattendance.stub.Slice1StubController).
 */
public interface Slice1Api {

    class LoginRequest {
        public final String email;
        public final String password;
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
        public BranchLocationWifiRequest(double latitude, double longitude, int geofenceRadiusMeters, List<String> approvedBssids) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.geofenceRadiusMeters = geofenceRadiusMeters;
            this.approvedBssids = approvedBssids;
        }
    }

    class FaceEnrollRequest {
        public final boolean livenessPassed;
        public final List<Double> faceEmbedding;
        public final String modelVersion;
        public FaceEnrollRequest(boolean livenessPassed, List<Double> faceEmbedding, String modelVersion) {
            this.livenessPassed = livenessPassed;
            this.faceEmbedding = faceEmbedding;
            this.modelVersion = modelVersion;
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
        public double latitude;
        public double longitude;
        public int geofenceRadiusMeters;
        public List<String> approvedBssids;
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
        public String status;
        public String modelVersion;
    }

    @POST("auth/login")
    Call<ApiEnvelope<LoginData>> login(@Body LoginRequest request);

    @POST("auth/refresh")
    Call<ApiEnvelope<RefreshData>> refresh(@Body RefreshRequest request);

    @PUT("branches/{branchId}/location-wifi")
    Call<ApiEnvelope<BranchDto>> updateBranchLocationWifi(
            @Path("branchId") String branchId,
            @Body BranchLocationWifiRequest request
    );

    @POST("biometrics/enroll")
    Call<ApiEnvelope<FaceEnrollData>> enrollFace(@Body FaceEnrollRequest request);
}
