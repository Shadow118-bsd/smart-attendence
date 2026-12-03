package com.smartattendance.stub;

import com.smartattendance.shared.ApiEnvelope;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * =========================================================================
 * [STUB FOR JOINT TESTING — EXTENDED MOBILE FIGMA SCREENS 08-24]
 * =========================================================================
 * Bổ sung các endpoint mẫu cho bộ màn hình 03 — HR, Schedule & Manager trên Android
 * mà không làm thay đổi hay phá vỡ contract Slice 1-3 hiện có.
 */
@RestController
@RequestMapping("/api/v1")
@Profile("dev-stub")
public class MobileFigmaStubController {

    private static final String STUB_MODE = "DEV_STUB_FOR_JOINT_TESTING";

    private final List<NotificationDto> notifications = new CopyOnWriteArrayList<>();

    public record UserProfileDetailDto(
            String id,
            String employeeCode,
            String fullName,
            String email,
            String role,
            String roleLabel,
            String employmentType,
            String orgType,
            String department,
            String workplaceName,
            String contractType,
            String payrollModeLabel,
            String joinDate,
            boolean faceEnrolled,
            String trustedDeviceName,
            double remainingLeaveDays,
            int linkedWifiCount,
            int geofenceRadiusMeters
    ) {}

    public record DirectoryEmployeeDto(
            String id,
            String initials,
            String fullName,
            String employeeCode,
            String roleTitle,
            String department,
            String workplace,
            String presenceStatus,
            String presenceLabel,
            String phoneNumber
    ) {}

    public record NotificationDto(
            String id,
            String type,
            String title,
            String body,
            String timeLabel,
            boolean unread,
            String referenceId
    ) {}

    public record ViolationDto(
            String id,
            String code,
            String title,
            String shiftDateLabel,
            String awayWindow,
            int awayMinutes,
            int remainingHoursToAppeal
    ) {}

    public record WeeklyShiftItemDto(
            String id,
            int dayIndex,
            String dayLabel,
            String dateNumber,
            String title,
            String timeRange,
            String branchName,
            String status,
            String statusLabel,
            String note,
            boolean canSwap
    ) {}

    public record SwapCandidateDto(
            String id,
            String initials,
            String fullName,
            String availabilityNote,
            boolean preAgreed
    ) {}

    public record ShiftSwapSubmitRequest(
            String targetColleagueId,
            String targetColleagueName,
            String reason
    ) {}

    public record LivePresenceSummaryDto(
            int inShiftCount,
            int onBreakCount,
            int tempOutCount,
            int warningCount,
            String currentShiftLabel,
            List<LivePresenceItemDto> items
    ) {}

    public record LivePresenceItemDto(
            String initials,
            String fullName,
            String detailLine,
            String status,
            String statusLabel,
            String branchId
    ) {}

    public record TimesheetDayEntryDto(
            String dateAndShift,
            String timeBreakdown,
            String badgeLabel,
            String badgeTone,
            String hoursLabel
    ) {}

    public record TimesheetDetailDto(
            String periodLabel,
            String workDaysLabel,
            String totalHoursLabel,
            int warningCount,
            List<TimesheetDayEntryDto> entries
    ) {}

    public record PayslipLineItemDto(
            String label,
            String amountLabel,
            String tone
    ) {}

    public record PayslipDetailDto(
            String periodLabel,
            String mode,
            String netAmountLabel,
            String summaryLine,
            List<PayslipLineItemDto> items
    ) {}

    public record ChangePasswordRequest(String currentPassword, String newPassword) {}

    public MobileFigmaStubController() {
        notifications.add(new NotificationDto(
                "noti-1", "VIOLATION_ALERT",
                "Cảnh báo rời khu vực làm việc",
                "Hệ thống ghi nhận bạn rời vùng chấm công lúc 10:15. Chạm để gửi giải trình cho quản lý.",
                "10:15 • Hôm nay", true, "VIO-4092"
        ));
        notifications.add(new NotificationDto(
                "noti-2", "REQUEST_APPROVED",
                "Đơn nghỉ phép đã được phê duyệt",
                "Quản lý Lê Thảo Linh đã duyệt đơn xin nghỉ phép ngày 28/11 của bạn.",
                "16:40 • Hôm qua", false, "req-seed-001"
        ));
        notifications.add(new NotificationDto(
                "noti-3", "SHIFT_UPDATED",
                "Lịch phân ca tuần mới đã cập nhật",
                "Bạn có 5 ca làm việc trong tuần tới (Ca sáng 07-11 & Ca chiều 13-17).",
                "09:00 • 2 ngày trước", false, "week-01-07"
        ));
        notifications.add(new NotificationDto(
                "noti-4", "PAYSLIP_READY",
                "Phiếu lương tháng 11 đã sẵn sàng",
                "Kiểm tra chi tiết giờ công, phụ cấp và thu nhập thực nhận trong mục Bảng công & Lương.",
                "08:30 • 3 ngày trước", false, "ps-202611"
        ));
    }

    @GetMapping("/users/me")
    public ResponseEntity<ApiEnvelope<UserProfileDetailDto>> getMe(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValid(authHeader)) return unauthorized();
        boolean isMgr = isManager(authHeader);
        boolean isOfficeEmp = isOfficeEmployee(authHeader);
        boolean isCafeFulltime = isCafeFulltimeEmployee(authHeader);
        String orgType = Slice1StubController.getCurrentOrgType();
        UserProfileDetailDto dto;
        if (isMgr) {
            dto = new UserProfileDetailDto(
                    "u-mgr-01", "MGR001", "Trần Quản Lý", "manager@demo.vn",
                    "MANAGER", "Quản lý", "MONTHLY_FIXED", orgType,
                    "Vận hành & Nhân sự", "CAFE".equals(orgType) ? "Quán Cafe Q1" : "FPT Tower / Quán Cafe Q1",
                    "Toàn thời gian (Full-time)", "Lương tháng cố định (Full-time)",
                    "15/03/2025", true, "Android Device • Đang dùng", 9.5, 3, 500
            );
        } else if (isOfficeEmp) {
            dto = new UserProfileDetailDto(
                    "u-off-01", "OF001", "Lê Văn Phòng", "office_emp@demo.vn",
                    "EMPLOYEE", "Nhân viên", "MONTHLY_FIXED", orgType,
                    "Phòng Kỹ thuật", "Văn phòng FPT Tower",
                    "Toàn thời gian (Full-time)", "Lương tháng cố định (Full-time)",
                    "15/03/2025", true, "Android Device • Đang dùng", 11.0, 2, 300
            );
        } else if (isCafeFulltime) {
            dto = new UserProfileDetailDto(
                    "u-cafe-ft-01", "CF002", "Trần Pha Chế Full-time", "cafe_fulltime@demo.vn",
                    "EMPLOYEE", "Cửa hàng trưởng / Pha chế chính", "MONTHLY_FIXED", orgType,
                    "Vận hành Quán Cafe", "Quán Cafe Q1",
                    "Toàn thời gian (Full-time)", "Lương tháng cố định (Full-time)",
                    "15/03/2025", true, "Android Device • Đang dùng", 10.0, 2, 150
            );
        } else {
            dto = new UserProfileDetailDto(
                    "u-cafe-01", "CF001", "Nguyễn Barista", "cafe_emp@demo.vn",
                    "EMPLOYEE", "Nhân viên", "HOURLY_SHIFT", orgType,
                    "Pha chế Cafe", "Quán Cafe Q1",
                    "Bán thời gian (Part-time)", "Lương giờ / Ca xoay & Ca gãy (Part-time)",
                    "15/03/2025", true, "Android Device • Đang dùng", 4.5, 2, 150
            );
        }
        return ResponseEntity.ok(ApiEnvelope.ok(dto, STUB_MODE));
    }

    @PostMapping("/auth/change-password")
    public ResponseEntity<ApiEnvelope<Map<String, Object>>> changePassword(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody ChangePasswordRequest req
    ) {
        if (!isValid(authHeader)) return unauthorized();
        if (req == null || req.newPassword() == null || req.newPassword().trim().length() < 8) {
            return ResponseEntity.badRequest().body(ApiEnvelope.fail(
                    "WEAK_PASSWORD", "Mật khẩu mới phải có ít nhất 8 ký tự.", false, Map.of(), STUB_MODE));
        }
        return ResponseEntity.ok(ApiEnvelope.ok(Map.of("updated", true, "updatedAt", Instant.now().toString()), STUB_MODE));
    }

    @PostMapping("/auth/logout")
    public ResponseEntity<ApiEnvelope<Map<String, Object>>> logout(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(Map.of("loggedOut", true), STUB_MODE));
    }

    @GetMapping("/directory/employees")
    public ResponseEntity<ApiEnvelope<List<DirectoryEmployeeDto>>> getDirectory(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValid(authHeader)) return unauthorized();
        List<DirectoryEmployeeDto> list = List.of(
                new DirectoryEmployeeDto("u-1", "HN", "Trần Hoàng Nam", "NV8912", "Trưởng ca", "Pha chế Cafe", "Quán Cafe Q1", "IN_SHIFT", "Đang trong ca", "0901234561"),
                new DirectoryEmployeeDto("u-2", "TL", "Lê Thảo Linh", "NV8802", "HR Manager", "Văn phòng", "Văn phòng", "IN_SHIFT", "Đang trong ca", "0901234562"),
                new DirectoryEmployeeDto("u-3", "PK", "Phạm Gia Khánh", "NV8940", "Barista Part-time", "Pha chế Cafe", "Ca sáng", "ON_BREAK", "Nghỉ giữa ca", "0901234563"),
                new DirectoryEmployeeDto("u-4", "MQ", "Đỗ Minh Quân", "NV8955", "Kỹ sư hệ thống", "Kỹ thuật", "Phòng Kỹ thuật", "TEMP_OUT", "Ra ngoài tạm", "0901234564")
        );
        return ResponseEntity.ok(ApiEnvelope.ok(list, STUB_MODE));
    }

    @GetMapping("/notifications")
    public ResponseEntity<ApiEnvelope<List<NotificationDto>>> getNotifications(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValid(authHeader)) return unauthorized();
        return ResponseEntity.ok(ApiEnvelope.ok(notifications, STUB_MODE));
    }

    @PostMapping("/notifications/read-all")
    public ResponseEntity<ApiEnvelope<Map<String, Object>>> markAllRead(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValid(authHeader)) return unauthorized();
        for (int i = 0; i < notifications.size(); i++) {
            NotificationDto n = notifications.get(i);
            notifications.set(i, new NotificationDto(n.id(), n.type(), n.title(), n.body(), n.timeLabel(), false, n.referenceId()));
        }
        return ResponseEntity.ok(ApiEnvelope.ok(Map.of("readAll", true), STUB_MODE));
    }

    @GetMapping("/attendance/violations")
    public ResponseEntity<ApiEnvelope<List<ViolationDto>>> getViolations(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValid(authHeader)) return unauthorized();
        List<ViolationDto> list = List.of(
                new ViolationDto(
                        "vio-4092", "#VIO-4092", "Cảnh báo vắng mặt",
                        "Ca chiều (01/12/2026)", "10:15 – 10:42", 27, 46
                )
        );
        return ResponseEntity.ok(ApiEnvelope.ok(list, STUB_MODE));
    }

    @GetMapping("/shifts/weekly")
    public ResponseEntity<ApiEnvelope<List<WeeklyShiftItemDto>>> getWeeklyShifts(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValid(authHeader)) return unauthorized();
        if (isCafeFulltimeEmployee(authHeader)) {
            List<WeeklyShiftItemDto> cafeFullWeek = List.of(
                    new WeeklyShiftItemDto("w-cf-ft-1", 1, "T3", "02", "Ca Cố Định Quán Cafe (Full-time)", "08:00 – 17:00", "Quán Cafe Q1", "IN_PROGRESS", "Đang diễn ra", "Toàn thời gian 8h • Nghỉ trưa 12:00 – 13:00", false),
                    new WeeklyShiftItemDto("w-cf-ft-2", 2, "T4", "03", "Ca Cố Định Quán Cafe (Full-time)", "08:00 – 17:00", "Quán Cafe Q1", "UPCOMING", "Sắp tới", "Toàn thời gian 8h • Lương tháng cố định", true),
                    new WeeklyShiftItemDto("w-cf-ft-3", 3, "T5", "04", "Ca Xoay Chiều Quán Cafe", "14:00 – 22:00", "Quán Cafe Q1", "UPCOMING", "Sắp tới", "Ca xoay 8h chia đều lịch trực cửa hàng", true)
            );
            return ResponseEntity.ok(ApiEnvelope.ok(cafeFullWeek, STUB_MODE));
        }
        if (isOfficeEmployee(authHeader)) {
            List<WeeklyShiftItemDto> officeWeek = List.of(
                    new WeeklyShiftItemDto("w-off-1", 1, "T3", "02", "Ca hành chính", "08:00 – 17:30", "Văn phòng FPT Tower", "IN_PROGRESS", "Đang diễn ra", "Nghỉ trưa cố định 12:00 – 13:30", false),
                    new WeeklyShiftItemDto("w-off-2", 2, "T4", "03", "Ca hành chính", "08:00 – 17:30", "Văn phòng FPT Tower", "UPCOMING", "Sắp tới", "Làm việc theo giờ hành chính cố định", false),
                    new WeeklyShiftItemDto("w-off-3", 3, "T5", "04", "Ca hành chính", "08:00 – 17:30", "Văn phòng FPT Tower", "UPCOMING", "Sắp tới", "Làm việc theo giờ hành chính cố định", false)
            );
            return ResponseEntity.ok(ApiEnvelope.ok(officeWeek, STUB_MODE));
        }
        List<WeeklyShiftItemDto> list = List.of(
                new WeeklyShiftItemDto("w-1", 1, "T3", "02", "Ca sáng (Ca gãy 4h)", "07:00 – 11:00", "Quán Cafe Q1", "COMPLETED", "Đã hoàn thành", "Ca ngắn không tính giờ nghỉ giữa ca", false),
                new WeeklyShiftItemDto("w-2", 1, "T3", "02", "Ca chiều (Ca gãy 4h)", "13:00 – 17:00", "Quán Cafe Q1", "IN_PROGRESS", "Đang diễn ra", "Nghỉ linh hoạt tối đa 30 phút trong ca", false),
                new WeeklyShiftItemDto("w-3", 1, "T3", "02", "Ca đêm (Qua 00:00)", "22:00 (T3) – 06:00 (T4)", "Văn phòng FPT Tower", "UPCOMING", "Sắp tới", "Phụ cấp ca đêm +30% • Nghỉ giữa ca 45 phút", true),
                new WeeklyShiftItemDto("w-4", 2, "T4", "03", "Ca sáng (Ca gãy 4h)", "07:00 – 11:00", "Quán Cafe Q1", "UPCOMING", "Sắp tới", "Vị trí: Pha chế • Có thể xin đổi ca trước 2 tiếng", true),
                new WeeklyShiftItemDto("w-5", 3, "T5", "04", "Ca hành chính", "08:00 – 17:30", "Văn phòng FPT Tower", "UPCOMING", "Sắp tới", "Nghỉ trưa cố định 12:00 – 13:30", true)
        );
        return ResponseEntity.ok(ApiEnvelope.ok(list, STUB_MODE));
    }

    @GetMapping("/shifts/{shiftId}/swap-candidates")
    public ResponseEntity<ApiEnvelope<List<SwapCandidateDto>>> getSwapCandidates(
            @PathVariable String shiftId,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValid(authHeader)) return unauthorized();
        List<SwapCandidateDto> candidates = List.of(
                new SwapCandidateDto("u-1", "HN", "Trần Hoàng Nam", "Trống lịch sáng T4 • Đã đồng ý", true),
                new SwapCandidateDto("u-3", "PK", "Phạm Gia Khánh", "Trống lịch sáng T4 • Barista", false)
        );
        return ResponseEntity.ok(ApiEnvelope.ok(candidates, STUB_MODE));
    }

    @PostMapping("/shifts/{shiftId}/swap-requests")
    public ResponseEntity<ApiEnvelope<Map<String, Object>>> submitShiftSwap(
            @PathVariable String shiftId,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody ShiftSwapSubmitRequest req
    ) {
        if (!isValid(authHeader)) return unauthorized();
        if (req == null || req.reason() == null || req.reason().isBlank()) {
            return ResponseEntity.badRequest().body(ApiEnvelope.fail("INVALID_REQUEST", "Vui lòng nhập lý do đổi ca.", false, Map.of(), STUB_MODE));
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiEnvelope.ok(Map.of(
                "swapId", "swap-" + UUID.randomUUID().toString().substring(0, 8),
                "shiftId", shiftId,
                "targetColleague", req.targetColleagueName() != null ? req.targetColleagueName() : "Đồng nghiệp",
                "status", "PENDING"
        ), STUB_MODE));
    }

    @GetMapping("/manager/live-presence")
    public ResponseEntity<ApiEnvelope<LivePresenceSummaryDto>> getLivePresence(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValid(authHeader)) return unauthorized();
        if (!isManager(authHeader)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiEnvelope.fail("FORBIDDEN", "Chỉ Quản lý mới xem được bảng hiện diện trực tiếp.", false, Map.of(), STUB_MODE));
        }
        LivePresenceSummaryDto dto = new LivePresenceSummaryDto(
                14, 2, 1, 1,
                "Trạng thái nhân sự ca chiều (13:00–17:00)",
                List.of(
                        new LivePresenceItemDto("PK", "Phạm Gia Khánh", "Rời khu vực 18p • Chưa báo", "WARNING", "Cảnh báo", "br-cafe-q1"),
                        new LivePresenceItemDto("MA", "Nguyễn Minh Anh", "Vào ca 13:00 • Wi-Fi Quán Cafe Q1", "IN_SHIFT", "Trong ca", "br-cafe-q1"),
                        new LivePresenceItemDto("HN", "Trần Hoàng Nam", "Nghỉ linh hoạt • Đã nghỉ 15/30 phút", "ON_BREAK", "Nghỉ giữa ca", "br-cafe-q1"),
                        new LivePresenceItemDto("MQ", "Đỗ Minh Quân", "Gặp khách hàng • Báo lúc 14:10", "TEMP_OUT", "Ra ngoài tạm", "br-office-hq")
                )
        );
        return ResponseEntity.ok(ApiEnvelope.ok(dto, STUB_MODE));
    }

    @GetMapping("/payroll/my-timesheet-details")
    public ResponseEntity<ApiEnvelope<TimesheetDetailDto>> getTimesheetDetails(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValid(authHeader)) return unauthorized();
        TimesheetDetailDto dto = new TimesheetDetailDto(
                "Tháng 12/2026", "21.5", "172h", 0,
                List.of(
                        new TimesheetDayEntryDto("01/12 • Ca gãy (Sáng + Chiều)", "07:00–11:02 • 13:00–17:05", "Đúng giờ", "SUCCESS", "8.0h"),
                        new TimesheetDayEntryDto("30/11 • Ca đêm qua 00:00", "22:00 (30/11) – 06:02 (01/12)", "Ca đêm +30%", "TEAL", "8.0h"),
                        new TimesheetDayEntryDto("29/11 • Ca hành chính", "08:02–17:35 (Nghỉ trưa 12–13:30)", "Đúng giờ", "SUCCESS", "8.0h"),
                        new TimesheetDayEntryDto("28/11 • Ca chiều (Cafe)", "13:18–17:00", "Đi muộn 18p", "WARNING", "3.7h")
                )
        );
        return ResponseEntity.ok(ApiEnvelope.ok(dto, STUB_MODE));
    }

    @GetMapping("/payroll/my-payslip-details")
    public ResponseEntity<ApiEnvelope<List<PayslipDetailDto>>> getPayslipDetails(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValid(authHeader)) return unauthorized();
        PayslipDetailDto office = new PayslipDetailDto(
                "Tháng 12/2026", "MONTHLY_FIXED",
                "18.450.000 đ",
                "Lương tháng cố định (Full-time) • 21.5 ngày công (172 giờ + 8h ca đêm)",
                List.of(
                        new PayslipLineItemDto("Lương cơ bản Full-time", "16.500.000 đ", "NORMAL"),
                        new PayslipLineItemDto("Phụ cấp ca đêm (+30% BLLĐ)", "+1.200.000 đ", "POSITIVE"),
                        new PayslipLineItemDto("Tăng ca OT (12 giờ × 150%)", "+1.850.000 đ", "POSITIVE"),
                        new PayslipLineItemDto("Phụ cấp ăn trưa / gửi xe", "+900.000 đ", "POSITIVE"),
                        new PayslipLineItemDto("BHXH & Thuế TNCN", "-2.000.000 đ", "NEGATIVE")
                )
        );
        PayslipDetailDto cafe = new PayslipDetailDto(
                "Tháng 12/2026", "HOURLY_SHIFT",
                "4.380.000 đ",
                "Lương giờ thực tế (Part-time / Xoay ca) • 112 giờ + 16h ca đêm (+30%)",
                List.of(
                        new PayslipLineItemDto("Lương giờ cơ bản (112h thực tế × 32k)", "3.584.000 đ", "NORMAL"),
                        new PayslipLineItemDto("Phụ cấp ca đêm (+30% × 16h)", "+496.000 đ", "POSITIVE"),
                        new PayslipLineItemDto("Thưởng chuyên cần & KPI ca", "+300.000 đ", "POSITIVE"),
                        new PayslipLineItemDto("Khấu trừ đi muộn / vi phạm", "0 đ", "NORMAL")
                )
        );
        return ResponseEntity.ok(ApiEnvelope.ok(List.of(office, cafe), STUB_MODE));
    }

    private boolean isValid(String authHeader) {
        return authHeader != null && authHeader.startsWith("Bearer STUB_");
    }

    private boolean isManager(String authHeader) {
        return authHeader != null && authHeader.startsWith("Bearer STUB_MGR_");
    }

    private boolean isOfficeEmployee(String authHeader) {
        return authHeader != null && authHeader.startsWith("Bearer STUB_EMP_OFF_");
    }

    private boolean isCafeFulltimeEmployee(String authHeader) {
        return authHeader != null && authHeader.startsWith("Bearer STUB_EMP_CF_FT_");
    }

    private <T> ResponseEntity<ApiEnvelope<T>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiEnvelope.fail("AUTH_TOKEN_EXPIRED", "Thiếu hoặc hết hạn JWT.", false, Map.of(), STUB_MODE));
    }
}
