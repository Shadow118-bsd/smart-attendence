package com.smartattendance.mobile.core.network;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;

/**
 * Retrofit contract đầy đủ cho phân hệ Quản trị Module 2, Vận hành Chuỗi Cafe & Báo cáo Lương M3 trên Android.
 */
public interface AdminPlatformApi {

    class OnboardingRequest {
        public final String organizationName;
        public final String orgType;
        public final String branchName;
        public final String branchType;
        public final String ownerName;
        public final String ownerEmail;
        public final String ownerPassword;
        public final Boolean seedDemoData;
        public final String closingTime;

        public OnboardingRequest(
                String organizationName,
                String orgType,
                String branchName,
                String branchType,
                String ownerName,
                String ownerEmail,
                String ownerPassword) {
            this(organizationName, orgType, branchName, branchType, ownerName, ownerEmail, ownerPassword, false, null);
        }

        public OnboardingRequest(
                String organizationName,
                String orgType,
                String branchName,
                String branchType,
                String ownerName,
                String ownerEmail,
                String ownerPassword,
                Boolean seedDemoData,
                String closingTime) {
            this.organizationName = organizationName;
            this.orgType = orgType;
            this.branchName = branchName;
            this.branchType = branchType;
            this.ownerName = ownerName;
            this.ownerEmail = ownerEmail;
            this.ownerPassword = ownerPassword;
            this.seedDemoData = seedDemoData;
            this.closingTime = closingTime;
        }
    }

    class OrganizationModeDto {
        public String orgType;
        public String organizationName;
        public int activeBranchCount;
    }

    class OrgModeRequest {
        public final String orgType;
        public final String organizationName;

        public OrgModeRequest(String orgType, String organizationName) {
            this.orgType = orgType;
            this.organizationName = organizationName;
        }
    }

    class AdminBranchDto {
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

    class BranchTempOutPolicyRequest {
        public final Integer maxTempOutCount;
        public final Integer maxTempOutMinutes;

        public BranchTempOutPolicyRequest(Integer maxTempOutCount, Integer maxTempOutMinutes) {
            this.maxTempOutCount = maxTempOutCount;
            this.maxTempOutMinutes = maxTempOutMinutes;
        }
    }

    class CreateBranchRequest {
        public final String name;
        public final String address;
        public final double latitude;
        public final double longitude;
        public final int geofenceRadiusMeters;
        public final String branchType;
        public final List<String> approvedBssids;
        public final String closingTime;

        public CreateBranchRequest(
                String name,
                String address,
                double latitude,
                double longitude,
                int geofenceRadiusMeters,
                String branchType,
                List<String> approvedBssids) {
            this(name, address, latitude, longitude, geofenceRadiusMeters, branchType, approvedBssids, null);
        }

        public CreateBranchRequest(
                String name,
                String address,
                double latitude,
                double longitude,
                int geofenceRadiusMeters,
                String branchType,
                List<String> approvedBssids,
                String closingTime) {
            this.name = name;
            this.address = address;
            this.latitude = latitude;
            this.longitude = longitude;
            this.geofenceRadiusMeters = geofenceRadiusMeters;
            this.branchType = branchType;
            this.approvedBssids = approvedBssids;
            this.closingTime = closingTime;
        }
    }

    class ManagedUserDto {
        public String id;
        public String employeeCode;
        public String fullName;
        public String email;
        public String role;
        public String employmentType;
        public String defaultBranchId;
        public String defaultBranchName;
        public boolean active;
        public boolean branchLocked;
        public String joinStatus;
        public BigDecimal hourlyRate;
        public String jobTitle;
        public String displayNameWithTitle;
    }

    class CreateUserRequest {
        public final String fullName;
        public final String email;
        public final String password;
        public final String role;
        public final String employmentType;
        public final String defaultBranchId;
        public final BigDecimal hourlyRate;
        public final String jobTitle;
        public final Boolean branchLocked;

        public CreateUserRequest(
                String fullName,
                String email,
                String password,
                String role,
                String employmentType,
                String defaultBranchId) {
            this(fullName, email, password, role, employmentType, defaultBranchId, null, null, null);
        }

        public CreateUserRequest(
                String fullName,
                String email,
                String password,
                String role,
                String employmentType,
                String defaultBranchId,
                BigDecimal hourlyRate,
                String jobTitle,
                Boolean branchLocked) {
            this.fullName = fullName;
            this.email = email;
            this.password = password;
            this.role = role;
            this.employmentType = employmentType;
            this.defaultBranchId = defaultBranchId;
            this.hourlyRate = hourlyRate;
            this.jobTitle = jobTitle;
            this.branchLocked = branchLocked;
        }
    }

    class UpdateUserAccessRequest {
        public final String role;
        public final String employmentType;
        public final String defaultBranchId;
        public final Boolean active;
        public final Boolean branchLocked;
        public final BigDecimal hourlyRate;
        public final String jobTitle;

        public UpdateUserAccessRequest(
                String role, String employmentType, String defaultBranchId, Boolean active) {
            this(role, employmentType, defaultBranchId, active, null, null, null);
        }

        public UpdateUserAccessRequest(
                String role,
                String employmentType,
                String defaultBranchId,
                Boolean active,
                Boolean branchLocked,
                BigDecimal hourlyRate,
                String jobTitle) {
            this.role = role;
            this.employmentType = employmentType;
            this.defaultBranchId = defaultBranchId;
            this.active = active;
            this.branchLocked = branchLocked;
            this.hourlyRate = hourlyRate;
            this.jobTitle = jobTitle;
        }
    }

    class UpdatePayRateRequest {
        public final String employmentType;
        public final BigDecimal hourlyRate;

        public UpdatePayRateRequest(String employmentType, BigDecimal hourlyRate) {
            this.employmentType = employmentType;
            this.hourlyRate = hourlyRate;
        }
    }

    class CreateBranchInviteRequest {
        public final Boolean requiresApproval;

        public CreateBranchInviteRequest(Boolean requiresApproval) {
            this.requiresApproval = requiresApproval;
        }
    }

    class BranchInviteDto {
        public String id;
        public String branchId;
        public String branchName;
        public String code;
        public String createdBy;
        public String createdByName;
        public boolean requiresApproval;
        public String status;
        public String expiresAt;
        public String createdAt;
    }

    class JoinByCodeRequest {
        public final String inviteCode;
        public final String fullName;
        public final String email;
        public final String password;
        public final String jobTitle;

        public JoinByCodeRequest(
                String inviteCode, String fullName, String email, String password, String jobTitle) {
            this.inviteCode = inviteCode;
            this.fullName = fullName;
            this.email = email;
            this.password = password;
            this.jobTitle = jobTitle;
        }
    }

    class JoinByCodeResponseDto {
        public String joinLogId;
        public String joinStatus;
        public String branchId;
        public String branchName;
        public String organizationName;
        public String orgType;
        public String message;
        public String accessToken;
        public String refreshToken;
        public Slice1Api.UserDto user;
        public List<Slice1Api.BranchDto> assignedBranches;
    }

    class MemberJoinLogDto {
        public String id;
        public String userId;
        public String fullName;
        public String email;
        public String jobTitle;
        public String displayNameWithTitle;
        public String branchId;
        public String branchName;
        public String inviteCode;
        public String invitedByName;
        public String approvedByName;
        public String status;
        public String joinedAt;
        public String unlinkedAt;
        public String unlinkedByName;
        public String reason;
    }

    class DecideJoinRequest {
        public final String decision;
        public final String reason;
        public final BigDecimal hourlyRate;
        public final String jobTitle;

        public DecideJoinRequest(String decision, String reason, BigDecimal hourlyRate, String jobTitle) {
            this.decision = decision;
            this.reason = reason;
            this.hourlyRate = hourlyRate;
            this.jobTitle = jobTitle;
        }
    }

    class UnlinkBranchRequest {
        public final String reason;
        public final Boolean deactivateUser;

        public UnlinkBranchRequest(String reason, Boolean deactivateUser) {
            this.reason = reason;
            this.deactivateUser = deactivateUser;
        }
    }

    class ShiftTemplateDto {
        public String id;
        public String branchId;
        public String branchType;
        public String name;
        public String shiftPattern;
        public int minRestMinutesBetweenShifts;
        public String startTime;
        public String endTime;
        public boolean crossesMidnight;
        public String breakPolicy;
        public String breakStartTime;
        public String breakEndTime;
        public Integer maxBreakMinutes;
        public boolean heartbeatEnabled;
        public int heartbeatIntervalMinutes;
    }

    class CreateShiftTemplateRequest {
        public final String name;
        public final String branchId;
        public final String branchType;
        public final String shiftPattern;
        public final Integer minRestMinutesBetweenShifts;
        public final String startTime;
        public final String endTime;
        public final boolean crossesMidnight;
        public final String breakPolicy;
        public final String breakStartTime;
        public final String breakEndTime;
        public final Integer maxBreakMinutes;
        public final Boolean heartbeatEnabled;
        public final Integer heartbeatIntervalMinutes;

        public CreateShiftTemplateRequest(
                String name,
                String branchId,
                String branchType,
                String shiftPattern,
                Integer minRestMinutesBetweenShifts,
                String startTime,
                String endTime,
                boolean crossesMidnight,
                String breakPolicy,
                String breakStartTime,
                String breakEndTime,
                Integer maxBreakMinutes,
                Boolean heartbeatEnabled,
                Integer heartbeatIntervalMinutes) {
            this.name = name;
            this.branchId = branchId;
            this.branchType = branchType;
            this.shiftPattern = shiftPattern;
            this.minRestMinutesBetweenShifts = minRestMinutesBetweenShifts;
            this.startTime = startTime;
            this.endTime = endTime;
            this.crossesMidnight = crossesMidnight;
            this.breakPolicy = breakPolicy;
            this.breakStartTime = breakStartTime;
            this.breakEndTime = breakEndTime;
            this.maxBreakMinutes = maxBreakMinutes;
            this.heartbeatEnabled = heartbeatEnabled;
            this.heartbeatIntervalMinutes = heartbeatIntervalMinutes;
        }
    }

    class RosterItemRequest {
        public final String userId;
        public final String branchId;
        public final String shiftTemplateId;
        public final String scheduledStartAt;
        public final String scheduledEndAt;
        public final String assignedPosition;
        public final Boolean allowMultiPositionSameShift;
        public final Integer maxPositionsPerShift;
        public final Boolean allowMultiEmployeeSamePosition;

        public RosterItemRequest(
                String userId,
                String branchId,
                String shiftTemplateId,
                String scheduledStartAt,
                String scheduledEndAt) {
            this(userId, branchId, shiftTemplateId, scheduledStartAt, scheduledEndAt, null, null, null, null);
        }

        public RosterItemRequest(
                String userId,
                String branchId,
                String shiftTemplateId,
                String scheduledStartAt,
                String scheduledEndAt,
                String assignedPosition) {
            this(
                    userId,
                    branchId,
                    shiftTemplateId,
                    scheduledStartAt,
                    scheduledEndAt,
                    assignedPosition,
                    null,
                    null,
                    null);
        }

        public RosterItemRequest(
                String userId,
                String branchId,
                String shiftTemplateId,
                String scheduledStartAt,
                String scheduledEndAt,
                String assignedPosition,
                Boolean allowMultiPositionSameShift,
                Integer maxPositionsPerShift,
                Boolean allowMultiEmployeeSamePosition) {
            this.userId = userId;
            this.branchId = branchId;
            this.shiftTemplateId = shiftTemplateId;
            this.scheduledStartAt = scheduledStartAt;
            this.scheduledEndAt = scheduledEndAt;
            this.assignedPosition = assignedPosition;
            this.allowMultiPositionSameShift = allowMultiPositionSameShift;
            this.maxPositionsPerShift = maxPositionsPerShift;
            this.allowMultiEmployeeSamePosition = allowMultiEmployeeSamePosition;
        }
    }

    class BulkRosterRequest {
        public final List<RosterItemRequest> items;

        public BulkRosterRequest(List<RosterItemRequest> items) {
            this.items = items;
        }
    }

    class AssignSplitShiftRequest {
        public final String userId;
        public final String branchId;
        public final String shiftTemplateId;
        public final String segment1StartAt;
        public final String segment1EndAt;
        public final String segment2StartAt;
        public final String segment2EndAt;
        public final String assignedPosition;

        public AssignSplitShiftRequest(
                String userId,
                String branchId,
                String shiftTemplateId,
                String segment1StartAt,
                String segment1EndAt,
                String segment2StartAt,
                String segment2EndAt) {
            this(
                    userId,
                    branchId,
                    shiftTemplateId,
                    segment1StartAt,
                    segment1EndAt,
                    segment2StartAt,
                    segment2EndAt,
                    null);
        }

        public AssignSplitShiftRequest(
                String userId,
                String branchId,
                String shiftTemplateId,
                String segment1StartAt,
                String segment1EndAt,
                String segment2StartAt,
                String segment2EndAt,
                String assignedPosition) {
            this.userId = userId;
            this.branchId = branchId;
            this.shiftTemplateId = shiftTemplateId;
            this.segment1StartAt = segment1StartAt;
            this.segment1EndAt = segment1EndAt;
            this.segment2StartAt = segment2StartAt;
            this.segment2EndAt = segment2EndAt;
            this.assignedPosition = assignedPosition;
        }
    }

    class BranchWorkShiftDto {
        public String id;
        public String branchId;
        public String userId;
        public String employeeName;
        public String employeeFullName;
        public String assignedPosition;
        public String shiftPattern;
        public String title;
        public String scheduledStartAt;
        public String scheduledEndAt;
        public boolean crossesMidnight;
        public String breakPolicy;
        public boolean heartbeatEnabled;
        public String status;
        public String splitGroupId;
    }

    class ManualAdjustmentAuditDto {
        public String requestId;
        public String requestType;
        public String employeeId;
        public String employeeDisplay;
        public String branchId;
        public String branchName;
        public String summary;
        public String employeeReason;
        public String approverId;
        public String approverName;
        public String approverComment;
        public String adjustedTimeRange;
        public String decidedAt;
        public String crossCheckStatus;
        public String crossCheckNote;
        public String crossCheckByName;
        public String crossCheckAt;
    }

    class ReviewManualAdjustmentRequest {
        public final String status;
        public final String note;

        public ReviewManualAdjustmentRequest(String status, String note) {
            this.status = status;
            this.note = note;
        }
    }

    class PayrollRunHeaderDto {
        public String id;
        public String periodStart;
        public String periodEnd;
        public String status;
        public long payslipCount;
        public long version;
        public String createdAt;
    }

    class UpsertRevenueRequest {
        public final String branchId;
        public final String revenueDate;
        public final BigDecimal totalRevenue;
        public final int orderCount;
        public final String note;

        public UpsertRevenueRequest(
                String branchId, String revenueDate, BigDecimal totalRevenue, int orderCount, String note) {
            this.branchId = branchId;
            this.revenueDate = revenueDate;
            this.totalRevenue = totalRevenue;
            this.orderCount = orderCount;
            this.note = note;
        }
    }

    class LockRevenueRequest {
        public final long expectedVersion;

        public LockRevenueRequest(long expectedVersion) {
            this.expectedVersion = expectedVersion;
        }
    }

    class CreateRevenueEditRequest {
        public final BigDecimal proposedRevenue;
        public final int proposedOrderCount;
        public final String reason;

        public CreateRevenueEditRequest(BigDecimal proposedRevenue, int proposedOrderCount, String reason) {
            this.proposedRevenue = proposedRevenue;
            this.proposedOrderCount = proposedOrderCount;
            this.reason = reason;
        }
    }

    class DecideRevenueEditRequest {
        public final String decision;
        public final long expectedVersion;
        public final String decisionNote;

        public DecideRevenueEditRequest(String decision, long expectedVersion, String decisionNote) {
            this.decision = decision;
            this.expectedVersion = expectedVersion;
            this.decisionNote = decisionNote;
        }
    }

    class DailyRevenueDto {
        public String id;
        public String branchId;
        public String branchName;
        public String revenueDate;
        public BigDecimal totalRevenue;
        public int orderCount;
        public String status;
        public long daysOpen;
        public String overdueTier;
        public boolean alert3dSent;
        public boolean alert7dSent;
        public String note;
        public String recordedByName;
        public String lockedByName;
        public String lockedAt;
        public long version;
    }

    class RevenueChangeLogDto {
        public String id;
        public String revenueId;
        public String action;
        public BigDecimal oldValue;
        public BigDecimal newValue;
        public String reason;
        public String actorName;
        public String approvedByName;
        public String createdAt;
    }

    class RevenueEditRequestDto {
        public String id;
        public String revenueId;
        public String branchId;
        public String branchName;
        public String revenueDate;
        public BigDecimal currentRevenue;
        public BigDecimal proposedRevenue;
        public int proposedOrderCount;
        public String reason;
        public String status;
        public String requestedByName;
        public String decidedByName;
        public String decisionNote;
        public String decidedAt;
        public long version;
        public String createdAt;
    }

    class OverdueRevenueAlertDto {
        public String revenueId;
        public String branchId;
        public String branchName;
        public String revenueDate;
        public BigDecimal totalRevenue;
        public long daysOpen;
        public String alertTier;
        public String message;
    }

    class DailySeriesPointDto {
        public String date;
        public BigDecimal totalRevenue;
        public BigDecimal lockedRevenue;
        public BigDecimal openRevenue;
        public int orderCount;
    }

    class BranchStaffMemberDto {
        public String id;
        public String employeeCode;
        public String fullName;
        public String jobTitle;
        public String displayNameWithTitle;
        public String role;
        public String employmentType;
        public BigDecimal hourlyRate;
        public boolean branchLocked;
    }

    class BranchRevenueBreakdownDto {
        public String branchId;
        public String branchName;
        public String address;
        public String branchType;
        public String closingTime;
        public int geofenceRadiusMeters;
        public int approvedWifiCount;
        public BigDecimal totalRevenue;
        public BigDecimal lockedRevenue;
        public BigDecimal openRevenue;
        public int orderCount;
        public BigDecimal payrollCost;
        public BigDecimal laborCostPercent;
        public String laborCostStatus;
        public int staffCount;
        public List<BranchStaffMemberDto> staff;
    }

    class RevenueSummaryDto {
        public String fromDate;
        public String toDate;
        public BigDecimal totalRevenue;
        public BigDecimal lockedRevenue;
        public BigDecimal openRevenue;
        public int totalOrders;
        public int lockedCount;
        public int openCount;
        public BigDecimal totalPayrollCost;
        public BigDecimal laborCostPercent;
        public String laborCostStatus;
        public List<OverdueRevenueAlertDto> overdueAlerts;
        public List<DailySeriesPointDto> dailySeries;
        public List<BranchRevenueBreakdownDto> branches;
        public List<DailyRevenueDto> revenues;
    }

    class OverdueCheckResultDto {
        public int alertsTriggered;
        public List<OverdueRevenueAlertDto> overdueEntries;
    }

    class AuditLogEntryDto {
        public String id;
        public String actorId;
        public String action;
        public String resourceType;
        public String resourceId;
        public String result;
        public Map<String, Object> context;
        public String createdAt;
    }

    class PayrollReportRowDto {
        public String payslipId;
        public String employeeId;
        public String employeeCode;
        public String employeeName;
        public String employmentType;
        public String branchId;
        public String branchName;
        public String periodLabel;
        public BigDecimal baseRateOrSalary;
        public int regularMinutes;
        public int otMinutes;
        public int nightMinutes;
        public int lateMinutes;
        public BigDecimal grossAmount;
        public BigDecimal deductionAmount;
        public BigDecimal netAmount;
        public String status;
        public boolean partialSlice;
    }

    class PayrollRunRequest {
        public final String periodStart;
        public final String periodEnd;
        public final String branchId;
        public final String previewVersion;
        public final List<String> employeeIds;

        public PayrollRunRequest(
                String periodStart,
                String periodEnd,
                String branchId,
                String previewVersion,
                List<String> employeeIds) {
            this.periodStart = periodStart;
            this.periodEnd = periodEnd;
            this.branchId = branchId;
            this.previewVersion = previewVersion;
            this.employeeIds = employeeIds;
        }
    }

    class PayrollPreviewIssueDto {
        public String shiftId;
        public String reason;
    }

    class PayrollPreviewEmployeeDto {
        public String employeeId;
        public String due;
        public List<PayrollPreviewIssueDto> issues;
    }

    class PayrollPreviewDto {
        public String previewVersion;
        public List<PayrollPreviewEmployeeDto> employees;
    }

    class PayrollRunResultDto {
        public String payrollRunId;
        public String periodStart;
        public String periodEnd;
        public long payslipCount;
        public String status;
    }

    class PayPolicyRequest {
        public final String name;
        public final String employmentType;
        public final BigDecimal baseRate;
        public final String roundingRule;
        public final String effectiveFrom;
        public final String effectiveTo;
        public final List<String> employeeIds;
        public final long version;

        public PayPolicyRequest(
                String name,
                String employmentType,
                BigDecimal baseRate,
                String roundingRule,
                String effectiveFrom,
                String effectiveTo,
                List<String> employeeIds,
                long version) {
            this.name = name;
            this.employmentType = employmentType;
            this.baseRate = baseRate;
            this.roundingRule = roundingRule;
            this.effectiveFrom = effectiveFrom;
            this.effectiveTo = effectiveTo;
            this.employeeIds = employeeIds;
            this.version = version;
        }
    }

    class PayPolicyUpdatedDto {
        public String id;
        public long version;
    }

    class ActivePolicyAssignmentDto {
        public String employeeId;
        public String policyId;
        public long version;
        public String employmentType;
        public String roundingRule;
        public String validFrom;
        public String validTo;
        public int assignedCount;
    }

    class BranchWorkHoursDto {
        public String branchId;
        public String branchName;
        public int staffCount;
        public int workedMinutes;
        public int regularMinutes;
        public int otMinutes;
        public int nightMinutes;
        public int scheduledShifts;
        public int completedShifts;
    }

    class DailyWorkHoursPointDto {
        public String date;
        public int workedMinutes;
        public int regularMinutes;
        public int otMinutes;
        public int nightMinutes;
        public int shiftCount;
    }

    class EmployeeWorkHoursRowDto {
        public String employeeId;
        public String employeeCode;
        public String fullName;
        public String displayNameWithTitle;
        public String branchId;
        public String branchName;
        public String role;
        public String employmentType;
        public BigDecimal hourlyRate;
        public int workedMinutes;
        public int regularMinutes;
        public int otMinutes;
        public int nightMinutes;
        public int lateMinutes;
        public int scheduledShifts;
        public int completedShifts;
    }

    class WorkHoursSummaryDto {
        public String fromDate;
        public String toDate;
        public String scopeLabel;
        public int totalWorkedMinutes;
        public int totalRegularMinutes;
        public int totalOtMinutes;
        public int totalNightMinutes;
        public int totalLateMinutes;
        public int totalScheduledShifts;
        public int totalCompletedShifts;
        public List<BranchWorkHoursDto> branches;
        public List<DailyWorkHoursPointDto> dailySeries;
        public List<EmployeeWorkHoursRowDto> employees;
    }

    class EmployeeWorkSessionDto {
        public String shiftId;
        public String workDate;
        public String branchName;
        public String scheduledRange;
        public String actualRange;
        public int workedMinutes;
        public int regularMinutes;
        public int otMinutes;
        public int nightMinutes;
        public int lateMinutes;
        public String status;
        public String statusLabel;
    }

    class EmployeeWorkHoursDetailDto {
        public String employeeId;
        public String employeeCode;
        public String fullName;
        public String displayNameWithTitle;
        public String branchId;
        public String branchName;
        public String role;
        public String employmentType;
        public BigDecimal hourlyRate;
        public String fromDate;
        public String toDate;
        public int totalWorkedMinutes;
        public int totalRegularMinutes;
        public int totalOtMinutes;
        public int totalNightMinutes;
        public int totalLateMinutes;
        public int scheduledShifts;
        public int completedShifts;
        public List<DailyWorkHoursPointDto> dailySeries;
        public List<EmployeeWorkSessionDto> sessions;
    }

    @POST("organizations/onboarding")
    Call<ApiEnvelope<Slice1Api.LoginData>> onboardOrganization(@Body OnboardingRequest request);

    @POST("auth/join-by-code")
    Call<ApiEnvelope<JoinByCodeResponseDto>> joinByCode(@Body JoinByCodeRequest request);

    @GET("organizations/mode")
    Call<ApiEnvelope<OrganizationModeDto>> getOrgMode();

    @PUT("organizations/mode")
    Call<ApiEnvelope<OrganizationModeDto>> updateOrgMode(@Body OrgModeRequest request);

    @GET("branches")
    Call<ApiEnvelope<List<AdminBranchDto>>> getBranches();

    @PUT("branches/{branchId}/temp-out-policy")
    Call<ApiEnvelope<AdminBranchDto>> updateBranchTempOutPolicy(
            @Path("branchId") String branchId, @Body BranchTempOutPolicyRequest request);

    @POST("branches")
    Call<ApiEnvelope<AdminBranchDto>> createBranch(@Body CreateBranchRequest request);

    @POST("branches/{branchId}/invites")
    Call<ApiEnvelope<BranchInviteDto>> createBranchInvite(
            @Path("branchId") String branchId, @Body CreateBranchInviteRequest request);

    @GET("branches/invites")
    Call<ApiEnvelope<List<BranchInviteDto>>> getBranchInvites(@Query("branchId") String branchId);

    @POST("branches/invites/{inviteId}/revoke")
    Call<ApiEnvelope<BranchInviteDto>> revokeBranchInvite(@Path("inviteId") String inviteId);

    @GET("branches/join-requests")
    Call<ApiEnvelope<List<MemberJoinLogDto>>> getJoinRequests(
            @Query("branchId") String branchId, @Query("status") String status);

    @POST("branches/join-requests/{joinLogId}/decision")
    Call<ApiEnvelope<MemberJoinLogDto>> decideJoinRequest(
            @Path("joinLogId") String joinLogId, @Body DecideJoinRequest request);

    @POST("users/{userId}/unlink-branch")
    Call<ApiEnvelope<MemberJoinLogDto>> unlinkBranchMember(
            @Path("userId") String userId, @Body UnlinkBranchRequest request);

    @GET("users")
    Call<ApiEnvelope<List<ManagedUserDto>>> getUsers(@Query("branchId") String branchId);

    @POST("users")
    Call<ApiEnvelope<ManagedUserDto>> createUser(@Body CreateUserRequest request);

    @PUT("users/{userId}/access")
    Call<ApiEnvelope<ManagedUserDto>> updateUserAccess(
            @Path("userId") String userId, @Body UpdateUserAccessRequest request);

    @PUT("users/{userId}/pay-rate")
    Call<ApiEnvelope<ManagedUserDto>> updateUserPayRate(
            @Path("userId") String userId, @Body UpdatePayRateRequest request);

    @POST("devices/{userId}/approve-reset")
    Call<ApiEnvelope<Map<String, Object>>> approveDeviceReset(@Path("userId") String userId);

    @GET("shifts/templates")
    Call<ApiEnvelope<List<ShiftTemplateDto>>> getShiftTemplates(@Query("branchId") String branchId);

    @POST("shifts/templates")
    Call<ApiEnvelope<ShiftTemplateDto>> createShiftTemplate(
            @Body CreateShiftTemplateRequest request);

    @GET("branches/{branchId}/shifts")
    Call<ApiEnvelope<List<BranchWorkShiftDto>>> getBranchShifts(@Path("branchId") String branchId);

    @GET("branches/{branchId}/shifts")
    Call<ApiEnvelope<List<BranchWorkShiftDto>>> getBranchShiftsInRange(
            @Path("branchId") String branchId,
            @Query("from") String fromIso,
            @Query("to") String toIso);

    @POST("shifts/roster/bulk")
    Call<ApiEnvelope<List<BranchWorkShiftDto>>> bulkAssignRoster(@Body BulkRosterRequest request);

    @POST("shifts/roster/split")
    Call<ApiEnvelope<List<BranchWorkShiftDto>>> assignSplitShift(@Body AssignSplitShiftRequest request);

    @DELETE("shifts/{shiftId}")
    Call<ApiEnvelope<BranchWorkShiftDto>> cancelShift(@Path("shiftId") String shiftId);

    @GET("approvals/manual-adjustments")
    Call<ApiEnvelope<List<ManualAdjustmentAuditDto>>> getManualAdjustments(
            @Query("branchId") String branchId);

    @POST("approvals/manual-adjustments/{id}/review")
    Call<ApiEnvelope<ManualAdjustmentAuditDto>> reviewManualAdjustment(
            @Path("id") String requestId, @Body ReviewManualAdjustmentRequest request);

    @POST("revenues")
    Call<ApiEnvelope<DailyRevenueDto>> upsertRevenue(@Body UpsertRevenueRequest request);

    @POST("revenues/{id}/lock")
    Call<ApiEnvelope<DailyRevenueDto>> lockRevenue(
            @Path("id") String revenueId, @Body LockRevenueRequest request);

    @POST("revenues/{id}/edit-requests")
    Call<ApiEnvelope<RevenueEditRequestDto>> requestEditRevenue(
            @Path("id") String revenueId, @Body CreateRevenueEditRequest request);

    @GET("revenues/edit-requests")
    Call<ApiEnvelope<List<RevenueEditRequestDto>>> getRevenueEditRequests(
            @Query("status") String status);

    @POST("revenues/edit-requests/{requestId}/decision")
    Call<ApiEnvelope<RevenueEditRequestDto>> decideRevenueEditRequest(
            @Path("requestId") String requestId, @Body DecideRevenueEditRequest request);

    @GET("revenues/{id}/history")
    Call<ApiEnvelope<List<RevenueChangeLogDto>>> getRevenueHistory(@Path("id") String revenueId);

    @POST("revenues/check-overdue")
    Call<ApiEnvelope<OverdueCheckResultDto>> checkOverdueRevenues();

    @GET("revenues/summary")
    Call<ApiEnvelope<RevenueSummaryDto>> getRevenueSummary(
            @Query("from") String from, @Query("to") String to, @Query("branchId") String branchId);

    @GET("audit-logs")
    Call<ApiEnvelope<List<AuditLogEntryDto>>> getAuditLogs(@Query("limit") int limit);

    @GET("manager/live-presence")
    Call<ApiEnvelope<MobileExtendedApi.LivePresenceSummaryDto>> getLivePresence(
            @Query("branchId") String branchId);

    @GET("payroll/reports")
    Call<ApiEnvelope<List<PayrollReportRowDto>>> getPayrollReports(
            @Query("from") String from,
            @Query("to") String to,
            @Query("branchId") String branchId);

    @GET("payroll/policies")
    Call<ApiEnvelope<List<ActivePolicyAssignmentDto>>> getActivePayPolicies(
            @Query("from") String from, @Query("to") String to);

    @GET("analytics/work-hours/summary")
    Call<ApiEnvelope<WorkHoursSummaryDto>> getWorkHoursSummary(
            @Query("from") String from, @Query("to") String to, @Query("branchId") String branchId);

    @GET("analytics/work-hours/employees/{employeeId}")
    Call<ApiEnvelope<EmployeeWorkHoursDetailDto>> getEmployeeWorkHours(
            @Path("employeeId") String employeeId,
            @Query("from") String from,
            @Query("to") String to);

    @PUT("payroll/policies/{policyId}")
    Call<ApiEnvelope<PayPolicyUpdatedDto>> upsertPayPolicy(
            @Path("policyId") String policyId,
            @Header("Idempotency-Key") String idempotencyKey,
            @Body PayPolicyRequest request);

    @POST("payroll/runs/preview")
    Call<ApiEnvelope<PayrollPreviewDto>> previewPayrollRun(@Body PayrollRunRequest request);

    @GET("payroll/runs")
    Call<ApiEnvelope<List<PayrollRunHeaderDto>>> getPayrollRuns();

    @POST("payroll/runs")
    Call<ApiEnvelope<PayrollRunResultDto>> runPayroll(
            @Header("Idempotency-Key") String idempotencyKey,
            @Body PayrollRunRequest request);

    @POST("payroll/runs/{id}/pay")
    Call<ApiEnvelope<PayrollRunResultDto>> markPayrollRunPaid(@Path("id") String runId);
}
