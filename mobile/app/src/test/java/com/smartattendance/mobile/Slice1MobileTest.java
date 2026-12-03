package com.smartattendance.mobile;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.core.security.TokenRefreshAuthenticator;

import org.junit.Test;

import java.lang.reflect.Type;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class Slice1MobileTest {

    @Test
    public void rbac_canApproveRequests_onlyAllowsOwnerAdminManager() {
        assertTrue(SecureSessionManager.canApproveRequests("OWNER"));
        assertTrue(SecureSessionManager.canApproveRequests("manager"));
        assertTrue(SecureSessionManager.canApproveRequests("Admin"));
        assertFalse(SecureSessionManager.canApproveRequests("EMPLOYEE"));
        assertFalse(SecureSessionManager.canApproveRequests("HR"));
        assertFalse(SecureSessionManager.canApproveRequests(null));
    }

    @Test
    public void employmentType_detectsHourlyShiftForCafePartTime() {
        assertTrue(SecureSessionManager.isHourlyShiftWorker("HOURLY_SHIFT"));
        assertTrue(SecureSessionManager.isHourlyShiftWorker("hourly_shift"));
        assertFalse(SecureSessionManager.isHourlyShiftWorker("MONTHLY_FIXED"));
        assertFalse(SecureSessionManager.isHourlyShiftWorker(null));
    }

    @Test
    public void tokenRefreshAuthenticator_stopsAfterMaxRetriesOrMissingToken() {
        assertTrue(TokenRefreshAuthenticator.shouldAttemptRefresh(0, "STUB_REF_123"));
        assertFalse(TokenRefreshAuthenticator.shouldAttemptRefresh(1, "STUB_REF_123"));
        assertFalse(TokenRefreshAuthenticator.shouldAttemptRefresh(0, ""));
        assertFalse(TokenRefreshAuthenticator.shouldAttemptRefresh(0, null));
    }

    @Test
    public void apiEnvelope_parsesStubLoginJsonMatchingContract() {
        String sampleJson = "{"
                + "\"success\":true,"
                + "\"data\":{"
                + "  \"accessToken\":\"STUB_EMP_1\","
                + "  \"refreshToken\":\"STUB_REF_1\","
                + "  \"user\":{\"id\":\"u1\",\"employeeCode\":\"CF001\",\"fullName\":\"Barista\",\"email\":\"cafe_emp@demo.vn\",\"role\":\"EMPLOYEE\",\"employmentType\":\"HOURLY_SHIFT\"},"
                + "  \"assignedBranches\":[{\"id\":\"br-cafe-q1\",\"name\":\"Cafe Q1\",\"latitude\":10.7769,\"longitude\":106.7009,\"geofenceRadiusMeters\":150,\"approvedBssids\":[\"00:1A:2B:3C:4D:5E\"]}]"
                + "},"
                + "\"meta\":{\"mode\":\"DEV_STUB_FOR_JOINT_TESTING\"}"
                + "}";

        Type type = new TypeToken<ApiEnvelope<Slice1Api.LoginData>>() {}.getType();
        ApiEnvelope<Slice1Api.LoginData> env = new Gson().fromJson(sampleJson, type);

        assertTrue(env.success);
        assertNotNull(env.data);
        assertEquals("HOURLY_SHIFT", env.data.user.employmentType);
        assertEquals(1, env.data.assignedBranches.size());
        assertEquals("00:1A:2B:3C:4D:5E", env.data.assignedBranches.get(0).approvedBssids.get(0));
    }
}
