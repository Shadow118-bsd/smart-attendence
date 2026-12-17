package com.smartattendance.mobile.features.admin;

import com.smartattendance.mobile.core.network.AdminPlatformApi;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure Java real-time roster conflict validator enforcing:
 * 1) Strict partial/cross-shift time-overlap guard (e.g., 06:30-14:30 vs CA GÃY 09:00-15:00 -> ALWAYS error).
 * 2) Setting A: allowMultiPositionSameShift + maxPositionsPerShift (e.g., 2 vị trí).
 * 3) Setting B: allowMultiShiftPerDay (non-overlapping shifts on the same operational day).
 */
public final class RosterConflictValidator {

    public static final String ERR_INVALID_TIME = "INVALID_TIME";
    public static final String ERR_TIME_OVERLAP = "TIME_OVERLAP";
    public static final String ERR_DUPLICATE_POSITION = "DUPLICATE_POSITION";
    public static final String ERR_MULTI_POSITION_DISABLED = "MULTI_POSITION_DISABLED";
    public static final String ERR_MAX_POSITIONS_EXCEEDED = "MAX_POSITIONS_EXCEEDED";
    public static final String ERR_MULTI_SHIFT_DAY_DISABLED = "MULTI_SHIFT_DAY_DISABLED";
    public static final String ERR_MULTI_EMPLOYEE_POSITION_DISABLED = "MULTI_EMPLOYEE_POSITION_DISABLED";

    private static final DateTimeFormatter HH_MM =
            DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withZone(AdminUxFormatter.VN_ZONE);

    private RosterConflictValidator() {}

    public static final class RosterSettings {
        public final boolean allowMultiPositionSameShift;
        public final int maxPositionsPerShift;
        public final boolean allowMultiShiftPerDay;
        public final boolean allowMultiEmployeeSamePosition;

        public RosterSettings(
                boolean allowMultiPositionSameShift,
                int maxPositionsPerShift,
                boolean allowMultiShiftPerDay) {
            this(allowMultiPositionSameShift, maxPositionsPerShift, allowMultiShiftPerDay, false);
        }

        public RosterSettings(
                boolean allowMultiPositionSameShift,
                int maxPositionsPerShift,
                boolean allowMultiShiftPerDay,
                boolean allowMultiEmployeeSamePosition) {
            this.allowMultiPositionSameShift = allowMultiPositionSameShift;
            this.maxPositionsPerShift = Math.max(2, Math.min(5, maxPositionsPerShift));
            this.allowMultiShiftPerDay = allowMultiShiftPerDay;
            this.allowMultiEmployeeSamePosition = allowMultiEmployeeSamePosition;
        }

        public static RosterSettings defaults() {
            return new RosterSettings(false, 2, false, false);
        }
    }

    public static final class ValidationResult {
        public final boolean valid;
        public final String errorCode;
        public final String message;

        private ValidationResult(boolean valid, String errorCode, String message) {
            this.valid = valid;
            this.errorCode = errorCode;
            this.message = message;
        }

        public static ValidationResult ok() {
            return new ValidationResult(true, null, null);
        }

        public static ValidationResult error(String errorCode, String message) {
            return new ValidationResult(false, errorCode, message);
        }
    }

    /**
     * Kiểm tra trước tùy chỉnh ca khi người dùng nhấn 2 lần vào một ô ca:
     * Nếu ô đã có nhân viên và chưa bật "Nhiều nhân viên 1 vị trí", khóa thao tác thêm mới ngay.
     */
    public static ValidationResult checkCellCanAcceptNewAssignment(
            String blockTitle,
            String position,
            List<WeeklyRosterMatrixBuilder.CellEntry> cellEntries,
            RosterSettings settings) {
        RosterSettings effective = settings != null ? settings : RosterSettings.defaults();
        if (cellEntries != null && !cellEntries.isEmpty() && !effective.allowMultiEmployeeSamePosition) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < cellEntries.size(); i++) {
                if (i > 0) names.append(", ");
                names.append(cellEntries.get(i).employeeName);
            }
            return ValidationResult.error(
                    ERR_MULTI_EMPLOYEE_POSITION_DISABLED,
                    "Ô " + blockTitle + " • " + position + " đã có nhân viên (" + names + ") trong ca rồi.\n\n"
                            + "Hãy nhấn 1 lần vào ô và bấm 'Xóa' nhân viên cũ trước khi thêm mới, "
                            + "hoặc bật 'Nhiều nhân viên 1 vị trí' trong Tùy chỉnh ca.");
        }
        return ValidationResult.ok();
    }

    public static ValidationResult validate(
            String userId,
            String employeeName,
            LocalDate workDate,
            LocalTime startTime,
            LocalTime endTime,
            boolean crossesMidnight,
            String targetPosition,
            List<AdminPlatformApi.BranchWorkShiftDto> existingShifts,
            RosterSettings settings) {
        if (userId == null || userId.trim().isEmpty() || workDate == null) {
            return ValidationResult.ok();
        }
        if (startTime == null || endTime == null) {
            return ValidationResult.error(ERR_INVALID_TIME, "Vui lòng nhập đúng định dạng giờ HH:mm.");
        }
        LocalDate endDate = crossesMidnight ? workDate.plusDays(1) : workDate;
        Instant candStart = ZonedDateTime.of(workDate, startTime, AdminUxFormatter.VN_ZONE).toInstant();
        Instant candEnd = ZonedDateTime.of(endDate, endTime, AdminUxFormatter.VN_ZONE).toInstant();
        if (!candEnd.isAfter(candStart)) {
            return ValidationResult.error(ERR_INVALID_TIME, "Giờ ra ca phải sau giờ vào ca.");
        }

        RosterSettings effectiveSettings = settings != null ? settings : RosterSettings.defaults();
        String safeName = (employeeName != null && !employeeName.trim().isEmpty())
                ? employeeName.trim()
                : "Nhân viên";
        String candRange = String.format(Locale.ROOT, "%02d:%02d - %02d:%02d",
                startTime.getHour(), startTime.getMinute(), endTime.getHour(), endTime.getMinute());

        if (existingShifts == null || existingShifts.isEmpty()) {
            return ValidationResult.ok();
        }

        List<AdminPlatformApi.BranchWorkShiftDto> sameWindow = new ArrayList<>();
        List<AdminPlatformApi.BranchWorkShiftDto> sameDayOtherShifts = new ArrayList<>();
        String normalizedTargetPos = targetPosition != null ? targetPosition.trim() : "";

        for (AdminPlatformApi.BranchWorkShiftDto s : existingShifts) {
            if (s == null || "CANCELLED".equalsIgnoreCase(s.status)) continue;

            Instant exStart = parseInstant(s.scheduledStartAt);
            Instant exEnd = parseInstant(s.scheduledEndAt);
            if (exStart == null || exEnd == null || !exEnd.isAfter(exStart)) continue;

            // Check Setting C: Another employee already occupies the same position in this overlapping window
            if (!userId.equals(s.userId)) {
                if (!effectiveSettings.allowMultiEmployeeSamePosition
                        && !normalizedTargetPos.isEmpty()
                        && candStart.isBefore(exEnd)
                        && candEnd.isAfter(exStart)
                        && matchesPosition(s, normalizedTargetPos)) {
                    String otherName = (s.employeeFullName != null && !s.employeeFullName.trim().isEmpty())
                            ? s.employeeFullName.trim()
                            : (s.employeeName != null && !s.employeeName.trim().isEmpty()
                                    ? s.employeeName.trim()
                                    : "nhân viên khác");
                    return ValidationResult.error(
                            ERR_MULTI_EMPLOYEE_POSITION_DISABLED,
                            "Vị trí " + normalizedTargetPos + " trong khung " + candRange + " đã có " + otherName
                                    + ". Bật 'Nhiều nhân viên 1 vị trí' trong Tùy chỉnh ca để xếp thêm.");
                }
                continue;
            }

            if (exStart.equals(candStart) && exEnd.equals(candEnd)) {
                sameWindow.add(s);
                continue;
            }

            // Partial or cross-shift overlap -> NEVER allowed (regardless of checkboxes!)
            if (candStart.isBefore(exEnd) && candEnd.isAfter(exStart)) {
                String exTitle = (s.title != null && !s.title.trim().isEmpty()) ? s.title.trim() : "ca khác";
                String exRange = HH_MM.format(exStart) + " - " + HH_MM.format(exEnd);
                return ValidationResult.error(
                        ERR_TIME_OVERLAP,
                        "Trùng khung giờ! " + safeName + " đang làm " + exTitle + " (" + exRange
                                + "), xung đột với khung giờ " + candRange + ".");
            }

            LocalDate exDate = exStart.atZone(AdminUxFormatter.VN_ZONE).toLocalDate();
            if (exDate.equals(workDate)) {
                sameDayOtherShifts.add(s);
            }
        }

        // Check Setting A: Same exact shift window (multiple positions in 1 shift)
        if (!sameWindow.isEmpty()) {
            for (AdminPlatformApi.BranchWorkShiftDto s : sameWindow) {
                if (!normalizedTargetPos.isEmpty() && matchesPosition(s, normalizedTargetPos)) {
                    return ValidationResult.error(
                            ERR_DUPLICATE_POSITION,
                            safeName + " đã được xếp vào vị trí " + normalizedTargetPos + " trong ca này rồi.");
                }
            }
            if (!effectiveSettings.allowMultiPositionSameShift) {
                String firstPos = sameWindow.get(0).assignedPosition;
                String posSuffix = (firstPos != null && !firstPos.trim().isEmpty())
                        ? " (vị trí " + firstPos.trim() + ")"
                        : "";
                return ValidationResult.error(
                        ERR_MULTI_POSITION_DISABLED,
                        safeName + " đã có ca trong khung " + candRange + posSuffix
                                + ". Bật '1 nhân viên làm nhiều vị trí 1 ca' trong Tùy chỉnh ca để cho phép.");
            }
            if (sameWindow.size() >= effectiveSettings.maxPositionsPerShift) {
                return ValidationResult.error(
                        ERR_MAX_POSITIONS_EXCEEDED,
                        safeName + " đã đạt giới hạn tối đa " + effectiveSettings.maxPositionsPerShift
                                + " vị trí trong cùng 1 ca (" + candRange + ").");
            }
            return ValidationResult.ok();
        }

        // Check Setting B: Non-overlapping different shift on the same day
        if (!sameDayOtherShifts.isEmpty() && !effectiveSettings.allowMultiShiftPerDay) {
            AdminPlatformApi.BranchWorkShiftDto first = sameDayOtherShifts.get(0);
            Instant exStart = parseInstant(first.scheduledStartAt);
            Instant exEnd = parseInstant(first.scheduledEndAt);
            String exRange = (exStart != null && exEnd != null)
                    ? " (" + HH_MM.format(exStart) + " - " + HH_MM.format(exEnd) + ")"
                    : "";
            String exTitle = (first.title != null && !first.title.trim().isEmpty()) ? first.title.trim() : "ca khác";
            return ValidationResult.error(
                    ERR_MULTI_SHIFT_DAY_DISABLED,
                    safeName + " đã có " + exTitle + exRange
                            + " trong ngày này. Bật '1 nhân viên làm nhiều ca 1 ngày' trong Tùy chỉnh ca để cho phép.");
        }

        return ValidationResult.ok();
    }

    private static boolean matchesPosition(AdminPlatformApi.BranchWorkShiftDto s, String targetPos) {
        if (s == null || targetPos == null || targetPos.trim().isEmpty()) return false;
        String raw = s.assignedPosition;
        if (raw == null || raw.trim().isEmpty()) {
            if (s.employeeName != null && s.employeeName.contains(" - ")) {
                raw = s.employeeName.substring(s.employeeName.lastIndexOf(" - ") + 3).trim();
            }
        }
        if (raw == null || raw.trim().isEmpty()) return false;
        return canonicalPos(raw).equalsIgnoreCase(canonicalPos(targetPos));
    }

    private static String canonicalPos(String raw) {
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("barista") || lower.contains("pha chế")) return "Barista";
        if (lower.contains("phục vụ") || lower.contains("phuc vu") || lower.contains("server")) return "Phục vụ";
        if (lower.contains("thu ngân") || lower.contains("thu ngan") || lower.contains("cashier")) return "Thu ngân";
        return raw.trim();
    }

    private static Instant parseInstant(String iso) {
        if (iso == null || iso.trim().isEmpty()) return null;
        try {
            return OffsetDateTime.parse(iso.trim()).toInstant();
        } catch (Exception e) {
            try {
                return Instant.parse(iso.trim());
            } catch (Exception ex) {
                return null;
            }
        }
    }
}
