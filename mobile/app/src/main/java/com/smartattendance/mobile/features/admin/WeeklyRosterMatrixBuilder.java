package com.smartattendance.mobile.features.admin;

import com.smartattendance.mobile.core.network.AdminPlatformApi;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure Java builder constructing the weekly branch roster matrix (layout XepCaTuan)
 * directly from real PostgreSQL shifts & branch templates (0% hardcoded demo numbers).
 */
public final class WeeklyRosterMatrixBuilder {

    public static final String[] STANDARD_POSITIONS = {"Barista", "Phục vụ", "Thu ngân"};
    public static final String[] ASSIGNABLE_POSITIONS = {
        "Barista", "Phục vụ", "Thu ngân", "Bếp / Pha chế", "Vị trí khác..."
    };

    private static final DateTimeFormatter HH_MM =
            DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withZone(AdminUxFormatter.VN_ZONE);

    private WeeklyRosterMatrixBuilder() {}

    public static final class CellEntry {
        public final String shiftId;
        public final String employeeName;
        public final String position;
        public final String shiftTitle;
        public final String timeRange;
        public final double hours;
        public final boolean splitShift;
        public final String status;

        public CellEntry(
                String shiftId,
                String employeeName,
                String position,
                String shiftTitle,
                String timeRange,
                double hours,
                boolean splitShift,
                String status) {
            this.shiftId = shiftId;
            this.employeeName = employeeName;
            this.position = position;
            this.shiftTitle = shiftTitle;
            this.timeRange = timeRange;
            this.hours = hours;
            this.splitShift = splitShift;
            this.status = status;
        }
    }

    public static final class PositionRow {
        public final String position;
        public final double hoursPerShift;
        public final List<List<CellEntry>> dayCells; // size 7 (Mon=0..Sun=6)

        public PositionRow(String position, double hoursPerShift) {
            this.position = position;
            this.hoursPerShift = hoursPerShift;
            this.dayCells = new ArrayList<>(7);
            for (int i = 0; i < 7; i++) {
                this.dayCells.add(new ArrayList<>());
            }
        }
    }

    public static final class ShiftBlock {
        public final String key;
        public final String title;
        public final String timeSubtitle;
        public final int headerColor;
        public final double defaultHours;
        public final List<PositionRow> rows = new ArrayList<>();

        public ShiftBlock(
                String key, String title, String timeSubtitle, int headerColor, double defaultHours) {
            this.key = key;
            this.title = title;
            this.timeSubtitle = timeSubtitle;
            this.headerColor = headerColor;
            this.defaultHours = defaultHours;
        }
    }

    public static final class Matrix {
        public final LocalDate weekMonday;
        public final LocalDate weekSunday;
        public final List<ShiftBlock> blocks;
        public final int[] dailyShiftCounts; // size 7
        public final double[] dailyHours; // size 7
        public final int weeklyTotalShifts;
        public final double weeklyTotalHours;

        public Matrix(
                LocalDate weekMonday,
                List<ShiftBlock> blocks,
                int[] dailyShiftCounts,
                double[] dailyHours,
                int weeklyTotalShifts,
                double weeklyTotalHours) {
            this.weekMonday = weekMonday;
            this.weekSunday = weekMonday.plusDays(6);
            this.blocks = blocks;
            this.dailyShiftCounts = dailyShiftCounts;
            this.dailyHours = dailyHours;
            this.weeklyTotalShifts = weeklyTotalShifts;
            this.weeklyTotalHours = weeklyTotalHours;
        }
    }

    public static LocalDate mondayOf(LocalDate date) {
        LocalDate ref = date != null ? date : LocalDate.now(AdminUxFormatter.VN_ZONE);
        return ref.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    public static Matrix build(
            LocalDate anyDateInWeek,
            List<AdminPlatformApi.ShiftTemplateDto> templates,
            List<AdminPlatformApi.BranchWorkShiftDto> shifts) {
        return build(anyDateInWeek, templates, shifts, null);
    }

    public static Matrix build(
            LocalDate anyDateInWeek,
            List<AdminPlatformApi.ShiftTemplateDto> templates,
            List<AdminPlatformApi.BranchWorkShiftDto> shifts,
            Map<String, Double> customSplitHoursByPosition) {
        LocalDate monday = mondayOf(anyDateInWeek);
        LocalDate sunday = monday.plusDays(6);

        // 1. Seed the 5 canonical shift blocks matching the XepCaTuan layout palette
        //    with contiguous handoffs (giờ ra ca trước == giờ vào ca sau, covering full 24h).
        Map<String, ShiftBlock> blockMap = new LinkedHashMap<>();
        blockMap.put("MORNING", new ShiftBlock("MORNING", "CA SÁNG", "06:00 - 11:30", 0xFF5C3D2E, 5.5));
        blockMap.put("AFTERNOON", new ShiftBlock("AFTERNOON", "CA CHIỀU", "11:30 - 17:00", 0xFF2E6F65, 5.5));
        blockMap.put("EVENING", new ShiftBlock("EVENING", "CA TỐI", "17:00 - 22:00", 0xFF6D4C7D, 5.0));
        blockMap.put("NIGHT", new ShiftBlock("NIGHT", "CA ĐÊM", "22:00 - 06:00", 0xFFB4691E, 8.0));
        blockMap.put("SPLIT", new ShiftBlock("SPLIT", "CA GÃY", "Tùy chọn", 0xFF2C1E16, 4.0));

        if (templates != null) {
            for (AdminPlatformApi.ShiftTemplateDto t : templates) {
                if (t == null) continue;
                String key = classifyBlockKey(t.name, t.shiftPattern, t.crossesMidnight, parseStartHour(t.startTime));
                String range = formatTemplateRange(t.startTime, t.endTime);
                double hrs = computeTemplateHours(t.startTime, t.endTime, t.crossesMidnight);
                ShiftBlock existing = blockMap.get(key);
                if (existing != null) {
                    String sub = "SPLIT".equals(key) ? "Tùy chọn" : (range != null ? range : existing.timeSubtitle);
                    double effectiveHrs = "SPLIT".equals(key)
                            ? existing.defaultHours
                            : (hrs > 0 ? hrs : existing.defaultHours);
                    blockMap.put(key, new ShiftBlock(key, existing.title, sub, existing.headerColor, effectiveHrs));
                }
            }
        }

        // 2. Group real shifts inside [monday, sunday], merging split-shift pairs by splitGroupId
        List<NormalizedShift> normalized = normalizeShifts(shifts, monday, sunday);

        // 3. Collect operational shift positions ONLY (never management titles like "Quản lý cửa hàng")
        Set<String> allPositions = new LinkedHashSet<>(Arrays.asList(STANDARD_POSITIONS));
        for (NormalizedShift ns : normalized) {
            if (ns.position != null && !ns.position.trim().isEmpty() && !isManagementTitle(ns.position)) {
                allPositions.add(ns.position.trim());
            }
        }

        // 4. Create position rows for every shift block (per-position editable hours for CA GÃY)
        Map<String, Map<String, PositionRow>> rowLookup = new LinkedHashMap<>();
        for (ShiftBlock block : blockMap.values()) {
            Map<String, PositionRow> posMap = new LinkedHashMap<>();
            for (String pos : allPositions) {
                double rowHours = block.defaultHours;
                if ("SPLIT".equals(block.key) && customSplitHoursByPosition != null) {
                    Double custom = customSplitHoursByPosition.get(pos.toLowerCase(Locale.ROOT));
                    if (custom != null && custom > 0) {
                        rowHours = custom;
                    }
                }
                PositionRow row = new PositionRow(pos, rowHours);
                block.rows.add(row);
                posMap.put(pos.toLowerCase(Locale.ROOT), row);
            }
            rowLookup.put(block.key, posMap);
        }

        // 5. Place every real DB shift into its exact [block][position][day] cell and compute daily totals
        //    Deduplicate worked hours by (userId + timeRange + workDate) when 1 employee covers 2 positions in the SAME shift.
        int[] dailyShiftCounts = new int[7];
        double[] dailyHours = new double[7];
        int weeklyShifts = 0;
        double weeklyHours = 0.0;
        Set<String> countedEmployeeWindows = new LinkedHashSet<>();

        for (NormalizedShift ns : normalized) {
            int dayIdx = (int) (ns.workDate.toEpochDay() - monday.toEpochDay());
            if (dayIdx < 0 || dayIdx > 6) continue;

            Map<String, PositionRow> posMap = rowLookup.get(ns.blockKey);
            if (posMap == null) posMap = rowLookup.get("MORNING");
            PositionRow row = posMap.get(ns.position.toLowerCase(Locale.ROOT));
            if (row == null) {
                row = posMap.values().iterator().next();
            }

            row.dayCells.get(dayIdx).add(
                    new CellEntry(
                            ns.shiftId,
                            ns.employeeName,
                            ns.position,
                            ns.title,
                            ns.timeRange,
                            ns.hours,
                            ns.splitShift,
                            ns.status));

            dailyShiftCounts[dayIdx]++;
            weeklyShifts++;
            String dedupKey = ns.workDate + "|" + ns.userId + "|" + ns.timeRange;
            if (countedEmployeeWindows.add(dedupKey)) {
                dailyHours[dayIdx] += ns.hours;
                weeklyHours += ns.hours;
            }
        }

        return new Matrix(
                monday,
                new ArrayList<>(blockMap.values()),
                dailyShiftCounts,
                dailyHours,
                weeklyShifts,
                weeklyHours);
    }

    public static String formatHours(double hours) {
        if (hours <= 0.01) return "0.0h";
        return String.format(Locale.US, "%.1fh", hours);
    }

    public static String classifyBlockKey(
            String title, String shiftPattern, boolean crossesMidnight, int startHour) {
        if ("SPLIT_SHIFT".equalsIgnoreCase(shiftPattern)) return "SPLIT";
        String lower = title != null ? title.toLowerCase(Locale.ROOT) : "";
        if (lower.contains("gãy") || lower.contains("gay") || lower.contains("split")) return "SPLIT";
        if (lower.contains("đêm") || lower.contains("dem") || lower.contains("night") || crossesMidnight) {
            return "NIGHT";
        }
        if (lower.contains("tối") || lower.contains("toi") || lower.contains("evening")) return "EVENING";
        if (lower.contains("chiều") || lower.contains("chieu") || lower.contains("afternoon")) {
            return "AFTERNOON";
        }
        if (lower.contains("sáng") || lower.contains("sang") || lower.contains("morning")) return "MORNING";
        if (startHour >= 22 || startHour < 5) return "NIGHT";
        if (startHour >= 16) return "EVENING";
        if (startHour >= 12) return "AFTERNOON";
        return "MORNING";
    }

    private static List<NormalizedShift> normalizeShifts(
            List<AdminPlatformApi.BranchWorkShiftDto> shifts, LocalDate monday, LocalDate sunday) {
        List<NormalizedShift> out = new ArrayList<>();
        if (shifts == null || shifts.isEmpty()) return out;

        Map<String, List<AdminPlatformApi.BranchWorkShiftDto>> splitGroups = new LinkedHashMap<>();
        List<AdminPlatformApi.BranchWorkShiftDto> regular = new ArrayList<>();

        for (AdminPlatformApi.BranchWorkShiftDto s : shifts) {
            if (s == null || "CANCELLED".equalsIgnoreCase(s.status)) continue;
            if (s.splitGroupId != null && !s.splitGroupId.trim().isEmpty()) {
                splitGroups.computeIfAbsent(s.splitGroupId.trim(), k -> new ArrayList<>()).add(s);
            } else {
                regular.add(s);
            }
        }

        for (AdminPlatformApi.BranchWorkShiftDto s : regular) {
            Instant start = parseInstant(s.scheduledStartAt);
            Instant end = parseInstant(s.scheduledEndAt);
            if (start == null || end == null || !end.isAfter(start)) continue;
            ZonedDateTime vnStart = start.atZone(AdminUxFormatter.VN_ZONE);
            LocalDate workDate = vnStart.toLocalDate();
            if (workDate.isBefore(monday) || workDate.isAfter(sunday)) continue;

            double hours = Duration.between(start, end).toMinutes() / 60.0;
            String blockKey =
                    classifyBlockKey(s.title, s.shiftPattern, s.crossesMidnight, vnStart.getHour());
            boolean isSplitSingle = "SPLIT".equals(blockKey);
            String range = HH_MM.format(start) + " - " + HH_MM.format(end);
            out.add(
                    new NormalizedShift(
                            s.id,
                            s.userId != null ? s.userId : resolveShortName(s),
                            workDate,
                            blockKey,
                            resolvePosition(s),
                            resolveShortName(s),
                            s.title != null ? s.title : "Ca làm việc",
                            range,
                            hours,
                            isSplitSingle,
                            s.status != null ? s.status : "SCHEDULED"));
        }

        for (List<AdminPlatformApi.BranchWorkShiftDto> group : splitGroups.values()) {
            group.sort(Comparator.comparing(a -> a.scheduledStartAt != null ? a.scheduledStartAt : ""));
            AdminPlatformApi.BranchWorkShiftDto first = group.get(0);
            Instant firstStart = parseInstant(first.scheduledStartAt);
            if (firstStart == null) continue;
            LocalDate workDate = firstStart.atZone(AdminUxFormatter.VN_ZONE).toLocalDate();
            if (workDate.isBefore(monday) || workDate.isAfter(sunday)) continue;

            double totalHours = 0.0;
            StringBuilder rangeSb = new StringBuilder();
            for (AdminPlatformApi.BranchWorkShiftDto seg : group) {
                Instant st = parseInstant(seg.scheduledStartAt);
                Instant en = parseInstant(seg.scheduledEndAt);
                if (st == null || en == null || !en.isAfter(st)) continue;
                totalHours += Duration.between(st, en).toMinutes() / 60.0;
                if (rangeSb.length() > 0) rangeSb.append(" & ");
                rangeSb.append(HH_MM.format(st)).append("-").append(HH_MM.format(en));
            }
            if (totalHours <= 0) continue;

            out.add(
                    new NormalizedShift(
                            first.id,
                            first.userId != null ? first.userId : resolveShortName(first),
                            workDate,
                            "SPLIT",
                            resolvePosition(first),
                            resolveShortName(first),
                            first.title != null ? first.title : "Ca Gãy",
                            rangeSb.toString(),
                            totalHours,
                            true,
                            first.status != null ? first.status : "SCHEDULED"));
        }

        return out;
    }

    private static String resolvePosition(AdminPlatformApi.BranchWorkShiftDto s) {
        if (s.assignedPosition != null && !s.assignedPosition.trim().isEmpty()) {
            return canonicalizePosition(s.assignedPosition.trim());
        }
        if (s.employeeName != null && s.employeeName.contains(" - ")) {
            String suffix = s.employeeName.substring(s.employeeName.lastIndexOf(" - ") + 3).trim();
            if (!suffix.isEmpty()) return canonicalizePosition(suffix);
        }
        return "Phục vụ";
    }

    private static String canonicalizePosition(String raw) {
        if (raw == null || raw.trim().isEmpty() || isManagementTitle(raw)) {
            return "Phục vụ";
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        if (lower.contains("barista") || lower.contains("pha chế")) return "Barista";
        if (lower.contains("phục vụ") || lower.contains("phuc vu") || lower.contains("server")) {
            return "Phục vụ";
        }
        if (lower.contains("thu ngân") || lower.contains("thu ngan") || lower.contains("cashier")) {
            return "Thu ngân";
        }
        return raw;
    }

    public static boolean isManagementTitle(String raw) {
        if (raw == null) return false;
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        return lower.contains("quản lý")
                || lower.contains("quan ly")
                || lower.contains("manager")
                || lower.contains("chủ quán")
                || lower.contains("chủ hệ thống")
                || lower.contains("owner")
                || lower.contains("kế toán")
                || lower.contains("accountant")
                || lower.contains("nhân sự")
                || lower.contains("admin");
    }

    private static String resolveShortName(AdminPlatformApi.BranchWorkShiftDto s) {
        if (s.employeeFullName != null && !s.employeeFullName.trim().isEmpty()) {
            return s.employeeFullName.trim();
        }
        if (s.employeeName != null && !s.employeeName.trim().isEmpty()) {
            int dash = s.employeeName.indexOf(" - ");
            return dash > 0 ? s.employeeName.substring(0, dash).trim() : s.employeeName.trim();
        }
        return "Nhân sự";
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

    private static int parseStartHour(String hhmm) {
        if (hhmm == null || hhmm.length() < 2) return 8;
        try {
            return Integer.parseInt(hhmm.substring(0, 2));
        } catch (Exception e) {
            return 8;
        }
    }

    private static String formatTemplateRange(String start, String end) {
        if (start == null || end == null) return null;
        String s = start.length() >= 5 ? start.substring(0, 5) : start;
        String e = end.length() >= 5 ? end.substring(0, 5) : end;
        return s + " - " + e;
    }

    private static double computeTemplateHours(String start, String end, boolean crossesMidnight) {
        if (start == null || end == null) return 0.0;
        try {
            LocalTime st = LocalTime.parse(start.length() >= 5 ? start.substring(0, 5) : start);
            LocalTime en = LocalTime.parse(end.length() >= 5 ? end.substring(0, 5) : end);
            long mins = Duration.between(st, en).toMinutes();
            if (crossesMidnight || mins <= 0) mins += 24 * 60;
            return mins / 60.0;
        } catch (Exception e) {
            return 0.0;
        }
    }

    private static final class NormalizedShift {
        final String shiftId;
        final String userId;
        final LocalDate workDate;
        final String blockKey;
        final String position;
        final String employeeName;
        final String title;
        final String timeRange;
        final double hours;
        final boolean splitShift;
        final String status;

        NormalizedShift(
                String shiftId,
                String userId,
                LocalDate workDate,
                String blockKey,
                String position,
                String employeeName,
                String title,
                String timeRange,
                double hours,
                boolean splitShift,
                String status) {
            this.shiftId = shiftId;
            this.userId = userId;
            this.workDate = workDate;
            this.blockKey = blockKey;
            this.position = position;
            this.employeeName = employeeName;
            this.title = title;
            this.timeRange = timeRange;
            this.hours = hours;
            this.splitShift = splitShift;
            this.status = status;
        }
    }
}
