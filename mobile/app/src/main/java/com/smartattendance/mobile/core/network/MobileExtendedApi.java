package com.smartattendance.mobile.core.network;

import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Path;

/**
 * Retrofit contract mở rộng cho bộ 17 màn hình Figma 03 — HR, Schedule & Manager (08-24).
 */
public interface MobileExtendedApi {

    class UserProfileDetailDto {
        public String id;
        public String employeeCode;
        public String fullName;
        public String email;
        public String role;
        public String roleLabel;
        public String employmentType;
        public String orgType;
        public String department;
        public String workplaceName;
        public String contractType;
        public String payrollModeLabel;
        public String joinDate;
        public boolean faceEnrolled;
        public String trustedDeviceName;
        public double remainingLeaveDays;
        public int linkedWifiCount;
        public int geofenceRadiusMeters;
        public java.math.BigDecimal hourlyRate;
        public String jobTitle;
        public String displayNameWithTitle;
        public boolean branchLocked;
    }

    class DirectoryEmployeeDto {
        public String id;
        public String initials;
        public String fullName;
        public String employeeCode;
        public String roleTitle;
        public String department;
        public String workplace;
        public String presenceStatus;
        public String presenceLabel;
        public String phoneNumber;
    }

    class NotificationDto {
        public String id;
        public String type;
        public String title;
        public String body;
        public String timeLabel;
        public boolean unread;
        public String referenceId;
    }

    class ViolationDto {
        public String id;
        public String workShiftId;
        public String code;
        public String title;
        public String shiftDateLabel;
        public String awayWindow;
        public Integer awayMinutes;
        public Integer remainingHoursToAppeal;
    }

    class WeeklyShiftItemDto {
        public String id;
        public int dayIndex;
        public String dayLabel;
        public String dateNumber;
        public String title;
        public String timeRange;
        public String branchName;
        public String assignedPosition;
        public String status;
        public String statusLabel;
        public String note;
        public boolean canSwap;
    }

    class SwapCandidateDto {
        public String id;
        public String initials;
        public String fullName;
        public String availabilityNote;
        public boolean preAgreed;
    }

    class ShiftSwapSubmitRequest {
        public final String targetColleagueId;
        public final String targetColleagueName;
        public final String reason;

        public ShiftSwapSubmitRequest(String targetColleagueId, String targetColleagueName, String reason) {
            this.targetColleagueId = targetColleagueId;
            this.targetColleagueName = targetColleagueName;
            this.reason = reason;
        }
    }

    class LivePresenceItemDto {
        public String initials;
        public String fullName;
        public String detailLine;
        public String status;
        public String statusLabel;
        public String branchId;
        public boolean warning;
        public String alertId;
        public String alertStartedAt;
        public String alertLastOutsideAt;
        public String alertEndedAt;
        public boolean alertVerified;
    }

    class VerifyGeofenceAlertRequest {
        public final String startedAt;
        public final String endedAt;

        public VerifyGeofenceAlertRequest(String startedAt, String endedAt) {
            this.startedAt = startedAt;
            this.endedAt = endedAt;
        }
    }

    class LivePresenceSummaryDto {
        public int inShiftCount;
        public int onBreakCount;
        public int tempOutCount;
        public int warningCount;
        public String currentShiftLabel;
        public List<LivePresenceItemDto> items;
    }

    class TimesheetDayEntryDto {
        public String dateAndShift;
        public String timeBreakdown;
        public String badgeLabel;
        public String badgeTone;
        public String hoursLabel;
    }

    class TimesheetDetailDto {
        public String periodLabel;
        public String workDaysLabel;
        public String totalHoursLabel;
        public int warningCount;
        public List<TimesheetDayEntryDto> entries;
    }

    class PayslipLineItemDto {
        public String label;
        public String amountLabel;
        public String tone;
    }

    class PayslipDetailDto {
        public String periodLabel;
        public String mode;
        public String netAmountLabel;
        public String summaryLine;
        public List<PayslipLineItemDto> items;
    }

    class ChangePasswordRequest {
        public final String currentPassword;
        public final String newPassword;

        public ChangePasswordRequest(String currentPassword, String newPassword) {
            this.currentPassword = currentPassword;
            this.newPassword = newPassword;
        }
    }

    @GET("users/me")
    Call<ApiEnvelope<UserProfileDetailDto>> getMe();

    @POST("auth/change-password")
    Call<ApiEnvelope<Map<String, Object>>> changePassword(@Body ChangePasswordRequest request);

    @POST("auth/logout")
    Call<ApiEnvelope<Map<String, Object>>> logout();

    @GET("directory/employees")
    Call<ApiEnvelope<List<DirectoryEmployeeDto>>> getDirectory();

    @GET("notifications")
    Call<ApiEnvelope<List<NotificationDto>>> getNotifications();

    @POST("notifications/read-all")
    Call<ApiEnvelope<Map<String, Object>>> markAllNotificationsRead();

    @GET("attendance/violations")
    Call<ApiEnvelope<List<ViolationDto>>> getViolations();

    @GET("shifts/weekly")
    Call<ApiEnvelope<List<WeeklyShiftItemDto>>> getWeeklyShifts();

    @GET("shifts/{shiftId}/swap-candidates")
    Call<ApiEnvelope<List<SwapCandidateDto>>> getSwapCandidates(@Path("shiftId") String shiftId);

    @POST("shifts/{shiftId}/swap-requests")
    Call<ApiEnvelope<Map<String, Object>>> submitShiftSwap(
            @Path("shiftId") String shiftId,
            @Body ShiftSwapSubmitRequest request
    );

    @GET("manager/live-presence")
    Call<ApiEnvelope<LivePresenceSummaryDto>> getLivePresence();

    @retrofit2.http.POST("manager/geofence-alerts/{alertId}/verify")
    Call<ApiEnvelope<java.util.Map<String, Object>>> verifyGeofenceAlert(
            @retrofit2.http.Path("alertId") String alertId,
            @retrofit2.http.Body VerifyGeofenceAlertRequest request);

    @GET("payroll/my-timesheet-details")
    Call<ApiEnvelope<TimesheetDetailDto>> getTimesheetDetails();

    @GET("payroll/my-payslip-details")
    Call<ApiEnvelope<List<PayslipDetailDto>>> getPayslipDetails();
}
