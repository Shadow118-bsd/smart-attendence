package com.smartattendance.mobile.features.admin;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Bộ chuyển ngữ tiếng Việt sạch (REQ-UX-COPY) & xử lý thời gian lịch ca dùng chung cho Module 2 Mobile.
 */
public final class AdminUxFormatter {

    public static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter SHORT_DATE_TIME =
            DateTimeFormatter.ofPattern("dd/MM HH:mm", Locale.forLanguageTag("vi-VN"));

    private AdminUxFormatter() {}

    public static String formatRole(String role) {
        if (role == null) return "Nhân viên";
        return switch (role.trim().toUpperCase(Locale.ROOT)) {
            case "OWNER" -> "Chủ hệ thống";
            case "ADMIN" -> "Quản trị vận hành / IT";
            case "HR" -> "Nhân sự (HR)";
            case "ACCOUNTANT" -> "Kế toán";
            case "MANAGER" -> "Quản lý chi nhánh";
            default -> "Nhân viên";
        };
    }

    public static String formatOrgType(String orgType) {
        if (orgType == null) return "Mô hình Kết hợp";
        return switch (orgType.trim().toUpperCase(Locale.ROOT)) {
            case "OFFICE" -> "Văn phòng / Doanh nghiệp";
            case "CAFE" -> "Quán Cafe / F&B";
            default -> "Kết hợp (Văn phòng & Cafe)";
        };
    }

    public static String formatBranchType(String branchType) {
        return "CAFE".equalsIgnoreCase(branchType) ? "Quán Cafe" : "Văn phòng";
    }

    public static String formatEmploymentType(String employmentType) {
        return "HOURLY_SHIFT".equalsIgnoreCase(employmentType)
                ? "Lương giờ / Theo ca"
                : "Lương tháng cố định";
    }

    public static String formatShiftPattern(String pattern) {
        if (pattern == null) return "Ca cố định";
        return switch (pattern.trim().toUpperCase(Locale.ROOT)) {
            case "ROTATING" -> "Ca xoay";
            case "SPLIT_SHIFT" -> "Ca gãy";
            case "MINI_SHIFT" -> "Ca ngắn 4h–6h";
            case "OPEN_SHIFT" -> "Ca mở";
            case "FLEXTIME" -> "Giờ linh hoạt";
            default -> "Ca cố định";
        };
    }

    public static String formatBreakPolicy(String breakPolicy) {
        if (breakPolicy == null) return "Không nghỉ giữa ca";
        return switch (breakPolicy.trim().toUpperCase(Locale.ROOT)) {
            case "FIXED_WINDOW" -> "Nghỉ cố định theo khung giờ";
            case "FLEXIBLE_DURATION" -> "Nghỉ linh hoạt (có giới hạn phút)";
            default -> "Không nghỉ giữa ca";
        };
    }

    public static String formatPayrollIssue(String reason) {
        if (reason == null) return "Cần kiểm tra lại dữ liệu chấm công";
        return switch (reason.trim().toUpperCase(Locale.ROOT)) {
            case "MISSING_MARK" -> "Thiếu mốc vào ca hoặc ra ca";
            case "PENDING" -> "Đang có đơn giải trình chờ duyệt";
            case "POLICY_MISMATCH" -> "Chưa gán chính sách lương phù hợp kỳ này";
            case "NO_WORK_IN_PERIOD" -> "Chưa có công phát sinh trong kỳ";
            case "NO_STANDARD" -> "Chưa có lịch ca chuẩn trong kỳ";
            case "VERIFY_SHORTFALL" -> "Thiếu giờ làm so với lịch ca";
            case "VERIFY_EXTRA_TIME" -> "Có thời gian ngoài khung ca chưa duyệt OT";
            case "OVERLAP" -> "Có khung thời gian bị chồng lấn";
            default -> "Cần kiểm tra lại dữ liệu công";
        };
    }

    public static String formatRevenueStatus(String status) {
        return "LOCKED".equalsIgnoreCase(status) ? "Đã chốt khóa" : "Đang mở (chưa khóa)";
    }

    public static String formatRevenueEditStatus(String status) {
        if (status == null) return "Chờ duyệt";
        return switch (status.trim().toUpperCase(Locale.ROOT)) {
            case "APPROVED" -> "Đã phê duyệt";
            case "REJECTED" -> "Đã từ chối";
            default -> "Chờ Chủ duyệt";
        };
    }

    public static String formatRevenueAction(String action) {
        if (action == null) return "Cập nhật doanh thu";
        return switch (action.trim().toUpperCase(Locale.ROOT)) {
            case "CREATE" -> "Ghi nhận doanh thu mới";
            case "UPDATE_OPEN" -> "Chỉnh sửa khi đang mở";
            case "LOCK" -> "Chốt khóa doanh thu ngày";
            case "BLOCKED_EDIT_LOCKED" -> "Bị chặn sửa trực tiếp (đã khóa)";
            case "EDIT_REQUESTED" -> "Gửi yêu cầu điều chỉnh kèm lý do";
            case "EDIT_APPROVED" -> "Chủ hệ thống duyệt điều chỉnh";
            case "EDIT_REJECTED" -> "Chủ hệ thống từ chối điều chỉnh";
            case "ADJUSTMENT" -> "Điều chỉnh doanh thu";
            default -> "Thao tác doanh thu";
        };
    }

    public static String formatLaborCostStatus(String status) {
        if (status == null) return "Chưa có dữ liệu";
        return switch (status.trim().toUpperCase(Locale.ROOT)) {
            case "OPTIMAL" -> "Tối ưu (≤ 25%)";
            case "WARNING" -> "Cần theo dõi (25% – 35%)";
            case "HIGH" -> "Vượt ngưỡng (> 35%)";
            default -> "Chưa có doanh thu";
        };
    }

    public static String formatJoinStatus(String status) {
        if (status == null) return "Đã duyệt";
        return switch (status.trim().toUpperCase(Locale.ROOT)) {
            case "PENDING", "PENDING_APPROVAL" -> "Chờ duyệt gia nhập";
            case "REJECTED" -> "Đã từ chối";
            case "UNLINKED" -> "Đã hủy liên kết";
            default -> "Đã duyệt";
        };
    }

    public static String formatAuditAction(String action) {
        if (action == null || action.isBlank()) return "Thao tác hệ thống";
        return switch (action.trim().toUpperCase(Locale.ROOT)) {
            case "USER_LOGIN" -> "Đăng nhập hệ thống";
            case "USER_LOGOUT" -> "Đăng xuất khỏi hệ thống";
            case "LOGIN_FAILED", "USER_LOGIN_FAILED" -> "Đăng nhập thất bại";
            case "USER_LOGIN_PENDING_APPROVAL" -> "Chặn đăng nhập khi chưa duyệt gia nhập";
            case "DEVICE_BOUND" -> "Liên kết thiết bị tin cậy";
            case "LOGIN_DEVICE_MISMATCH" -> "Chặn đăng nhập từ thiết bị lạ";
            case "TOKEN_REUSE_DETECTED", "REFRESH_TOKEN_REUSE_DETECTED" -> "Phát hiện bất thường phiên đăng nhập";
            case "PASSWORD_CHANGED" -> "Đổi mật khẩu tài khoản";
            case "ORG_ONBOARDING", "ORG_ONBOARDED" -> "Khởi tạo tổ chức mới";
            case "ORG_MODE_UPDATED" -> "Cập nhật mô hình tổ chức";
            case "BRANCH_CREATED" -> "Tạo chi nhánh mới";
            case "BRANCH_LOCATION_WIFI_UPDATED" -> "Cập nhật GPS & Wi-Fi chi nhánh";
            case "BRANCH_ACCESS_DENIED" -> "Từ chối truy cập ngoài chi nhánh";
            case "BRANCH_INVITE_CREATED" -> "Tạo mã mời chi nhánh (1 giờ)";
            case "BRANCH_INVITE_REVOKED" -> "Thu hồi mã mời chi nhánh";
            case "BRANCH_JOIN_SUBMITTED" -> "Nhân viên gửi yêu cầu gia nhập chi nhánh";
            case "BRANCH_JOIN_AUTO_APPROVED" -> "Nhân viên gia nhập chi nhánh tự động";
            case "BRANCH_JOIN_APPROVED" -> "Duyệt nhân viên gia nhập chi nhánh";
            case "BRANCH_JOIN_REJECTED" -> "Từ chối yêu cầu gia nhập chi nhánh";
            case "BRANCH_JOIN_BLOCKED_LOCKED" -> "Chặn gia nhập khi đã gắn chi nhánh khác";
            case "BRANCH_MEMBER_UNLINKED" -> "Hủy liên kết nhân viên khỏi chi nhánh";
            case "USER_CREATED" -> "Tạo tài khoản nhân sự";
            case "USER_ACCESS_UPDATED" -> "Cập nhật vai trò / chi nhánh nhân sự";
            case "USER_PAY_RATE_UPDATED" -> "Cập nhật mức lương nhân sự";
            case "USER_ROLE_ESCALATION_DENIED", "USER_CREATE_DENIED" -> "Chặn vượt quyền cấp tài khoản";
            case "DEVICE_RESET_REQUESTED" -> "Gửi yêu cầu đổi thiết bị";
            case "DEVICE_RESET_APPROVED" -> "Duyệt mở khóa & reset thiết bị";
            case "SHIFT_TEMPLATE_CREATED" -> "Tạo mẫu ca làm việc mới";
            case "ROSTER_BULK_ASSIGNED" -> "Xếp lịch phân ca tuần";
            case "SPLIT_SHIFT_ASSIGNED" -> "Xếp ca gãy 2 khung giờ";
            case "SHIFT_SWAP_REQUESTED" -> "Gửi yêu cầu đổi ca";
            case "REQUEST_SUBMITTED", "HR_REQUEST_SUBMITTED" -> "Gửi đơn từ nhân sự";
            case "REQUEST_APPROVED", "HR_REQUEST_APPROVED" -> "Phê duyệt đơn từ";
            case "REQUEST_REJECTED", "HR_REQUEST_REJECTED" -> "Từ chối đơn từ";
            case "MANUAL_TIME_ADJUSTMENT_CROSSCHECK" -> "Đối soát điều chỉnh giờ thủ công";
            case "REVENUE_CREATED" -> "Ghi nhận doanh thu chi nhánh";
            case "REVENUE_UPDATED_OPEN" -> "Cập nhật doanh thu đang mở";
            case "REVENUE_LOCKED" -> "Chốt khóa doanh thu ngày";
            case "REVENUE_EDIT_BLOCKED_LOCKED" -> "Chặn sửa trực tiếp doanh thu đã khóa";
            case "REVENUE_EDIT_REQUESTED" -> "Gửi yêu cầu sửa doanh thu đã khóa";
            case "REVENUE_EDIT_APPROVED" -> "Duyệt sửa doanh thu đã khóa";
            case "REVENUE_EDIT_REJECTED" -> "Từ chối sửa doanh thu đã khóa";
            case "REVENUE_OVERDUE_3D_ALERT" -> "Cảnh báo quá 3 ngày chưa chốt doanh thu";
            case "REVENUE_OVERDUE_7D_ALERT" -> "Cảnh báo quá 7 ngày chưa chốt doanh thu";
            case "PAYROLL_POLICY" -> "Cập nhật chính sách lương";
            case "PAYROLL_RUN" -> "Chốt & khóa sổ kỳ lương";
            default -> "Thao tác hệ thống";
        };
    }

    public static String formatResourceType(String resourceType) {
        if (resourceType == null || resourceType.isBlank()) return "Hệ thống";
        return switch (resourceType.trim().toUpperCase(Locale.ROOT)) {
            case "USER" -> "Tài khoản";
            case "USER_DEVICE" -> "Thiết bị";
            case "SESSION" -> "Phiên đăng nhập";
            case "ORGANIZATION" -> "Tổ chức";
            case "BRANCH" -> "Chi nhánh";
            case "BRANCH_INVITE" -> "Mã mời chi nhánh";
            case "MEMBER_JOIN" -> "Gia nhập chi nhánh";
            case "BRANCH_REVENUE", "REVENUE_EDIT_REQUEST" -> "Doanh thu chi nhánh";
            case "SHIFT_TEMPLATE" -> "Mẫu ca";
            case "WORK_SHIFT" -> "Ca làm việc";
            case "SHIFT_SWAP" -> "Đổi ca";
            case "HR_REQUEST" -> "Đơn từ";
            case "PAYROLL" -> "Bảng lương";
            default -> "Hệ thống";
        };
    }

    public static String formatAuditResult(String result) {
        if (result == null) return "Hoàn tất";
        return switch (result.trim().toUpperCase(Locale.ROOT)) {
            case "SUCCESS" -> "Thành công";
            case "DENIED" -> "Bị từ chối quyền";
            case "FAILED" -> "Thất bại";
            default -> "Đã ghi nhận";
        };
    }

    public static String formatVnd(BigDecimal amount) {
        if (amount == null) return "—";
        NumberFormat nf = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        nf.setMaximumFractionDigits(0);
        return nf.format(amount) + " đ";
    }

    public static String formatHourlyRate(BigDecimal hourlyRate) {
        if (hourlyRate == null) return "Theo chính sách kỳ lương";
        return formatVnd(hourlyRate) + "/giờ";
    }

    public static String formatHours(int minutes) {
        return String.format(Locale.US, "%.1fh", minutes / 60.0);
    }

    public static String formatIsoToShortVn(String iso) {
        if (iso == null || iso.isBlank()) return "—";
        try {
            return Instant.parse(iso.trim()).atZone(VN_ZONE).format(SHORT_DATE_TIME);
        } catch (Exception e) {
            return iso.length() > 16 ? iso.substring(0, 16) : iso;
        }
    }

    /**
     * Tính khung thời gian ISO-8601 UTC cho một ca làm việc trên ngày làm việc giờ Việt Nam (+07:00),
     * tự động cộng 1 ngày cho giờ kết thúc nếu là ca qua nửa đêm (crossesMidnight hoặc end <= start).
     */
    public static String[] buildShiftIsoRange(
            String workDateYyyyMmDd, String startHm, String endHm, boolean crossesMidnight) {
        LocalDate date = LocalDate.parse(workDateYyyyMmDd.trim());
        LocalTime start = parseHm(startHm);
        LocalTime end = parseHm(endHm);
        boolean nextDay = crossesMidnight || !end.isAfter(start);
        ZonedDateTime startZdt = date.atTime(start).atZone(VN_ZONE);
        ZonedDateTime endZdt = (nextDay ? date.plusDays(1) : date).atTime(end).atZone(VN_ZONE);
        return new String[] {startZdt.toInstant().toString(), endZdt.toInstant().toString()};
    }

    public static String[] resolveMonthBounds(String yyyyMm) {
        YearMonth ym = YearMonth.parse(yyyyMm.trim());
        return new String[] {ym.atDay(1).toString(), ym.atEndOfMonth().toString()};
    }

    public static String currentMonthString() {
        return YearMonth.now(VN_ZONE).toString();
    }

    public static String todayDateString() {
        return LocalDate.now(VN_ZONE).toString();
    }

    private static LocalTime parseHm(String raw) {
        String s = raw == null ? "08:00" : raw.trim();
        if (s.length() >= 5) {
            s = s.substring(0, 5);
        }
        return LocalTime.parse(s);
    }
}
