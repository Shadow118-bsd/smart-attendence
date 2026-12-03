package com.smartattendance.mobile.core.evidence;

import com.smartattendance.mobile.core.network.Slice1Api;

import java.util.List;

/**
 * Port & nâng cấp từ AttendanceVerifier v1 sang Multi-Branch v2:
 * - Đối soát theo đúng BranchDto được phân công (hỗ trợ chuỗi quán cafe nhiều chi nhánh)
 * - Hỗ trợ chế độ khẩn cấp emergencyGpsOnlyMode khi quán đổi router Wi-Fi
 * - Chặn tuyệt đối GPS null/(0,0), Fake GPS (isMock), ngoài Geofence, sai BSSID, fail Liveness
 */
public class MultiBranchAttendanceVerifier {

    public enum ErrorType {
        NONE,
        BRANCH_CONFIG_MISSING,
        WIFI_FAILED,
        GPS_FAILED,
        GPS_MOCK_DETECTED,
        FACE_FAILED,
        LIVENESS_FAILED
    }

    public static class VerificationResult {
        public final boolean facePassed;
        public final boolean gpsPassed;
        public final boolean wifiPassed;
        public final double distanceMeters;
        public final ErrorType errorType;

        public VerificationResult(boolean facePassed, boolean gpsPassed, boolean wifiPassed, double distanceMeters, ErrorType errorType) {
            this.facePassed = facePassed;
            this.gpsPassed = gpsPassed;
            this.wifiPassed = wifiPassed;
            this.distanceMeters = distanceMeters;
            this.errorType = errorType;
        }

        public boolean isFullyValid() {
            return facePassed && gpsPassed && wifiPassed && errorType == ErrorType.NONE;
        }
    }

    public static double calculateHaversineMeters(double lat1, double lon1, double lat2, double lon2) {
        final double R = 6371000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return R * c;
    }

    public static VerificationResult verifyForBranch(
            Slice1Api.BranchDto branch,
            boolean emergencyGpsOnlyMode,
            boolean wifiConnected,
            String currentBssid,
            Double lat,
            Double lng,
            boolean isMockLocation,
            boolean faceVerified,
            boolean livenessPassed
    ) {
        if (branch == null) {
            return new VerificationResult(false, false, false, 0, ErrorType.BRANCH_CONFIG_MISSING);
        }

        ErrorType error = ErrorType.NONE;

        // 1. Wi-Fi BSSID check (có thể bỏ qua nếu chi nhánh bật emergencyGpsOnlyMode khi đổi router)
        boolean wifiPassed;
        if (emergencyGpsOnlyMode) {
            wifiPassed = true;
        } else {
            wifiPassed = wifiConnected && isBssidApproved(currentBssid, branch.approvedBssids);
            if (!wifiPassed) {
                error = ErrorType.WIFI_FAILED;
            }
        }

        // 2. GPS & Anti-Mock check
        boolean gpsPassed;
        double distance = 0;
        if (lat == null || lng == null || (lat == 0.0 && lng == 0.0)) {
            gpsPassed = false;
            if (error == ErrorType.NONE) error = ErrorType.GPS_FAILED;
        } else if (isMockLocation) {
            gpsPassed = false;
            if (error == ErrorType.NONE) error = ErrorType.GPS_MOCK_DETECTED;
        } else {
            distance = calculateHaversineMeters(lat, lng, branch.latitude, branch.longitude);
            gpsPassed = distance <= branch.geofenceRadiusMeters;
            if (!gpsPassed && error == ErrorType.NONE) error = ErrorType.GPS_FAILED;
        }

        // 3. Face Liveness & Verification check
        boolean facePassed = faceVerified && livenessPassed;
        if (!facePassed && error == ErrorType.NONE) {
            error = !livenessPassed ? ErrorType.LIVENESS_FAILED : ErrorType.FACE_FAILED;
        }

        return new VerificationResult(facePassed, gpsPassed, wifiPassed, distance, error);
    }

    private static boolean isBssidApproved(String bssid, List<String> approvedBssids) {
        if (bssid == null || bssid.trim().isEmpty() || "UNKNOWN".equalsIgnoreCase(bssid.trim())) {
            return false;
        }
        if (approvedBssids == null || approvedBssids.isEmpty()) {
            return true;
        }
        for (String allowed : approvedBssids) {
            if (allowed != null && allowed.trim().equalsIgnoreCase(bssid.trim())) {
                return true;
            }
        }
        return false;
    }
}
