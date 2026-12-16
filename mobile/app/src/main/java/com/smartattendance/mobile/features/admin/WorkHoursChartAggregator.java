package com.smartattendance.mobile.features.admin;

import com.smartattendance.mobile.core.network.AdminPlatformApi;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Bộ tổng hợp dữ liệu biểu đồ giờ công theo Chi nhánh / Ngày / Tuần bằng Java thuần (0 thư viện ngoài).
 */
public final class WorkHoursChartAggregator {

    public enum Granularity {
        DAY,
        WEEK
    }

    public static final class Bucket {
        public final String key;
        public final String label;
        public final String detailTitle;
        public final int totalMinutes;
        public final int regularMinutes;
        public final int otMinutes;
        public final int nightMinutes;
        public final int shiftCount;

        public Bucket(
                String key,
                String label,
                String detailTitle,
                int totalMinutes,
                int regularMinutes,
                int otMinutes,
                int nightMinutes,
                int shiftCount) {
            this.key = key;
            this.label = label;
            this.detailTitle = detailTitle;
            this.totalMinutes = totalMinutes;
            this.regularMinutes = regularMinutes;
            this.otMinutes = otMinutes;
            this.nightMinutes = nightMinutes;
            this.shiftCount = shiftCount;
        }
    }

    private static final DateTimeFormatter DD_MM = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);
    private static final DateTimeFormatter DD_MM_YYYY = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT);

    private WorkHoursChartAggregator() {}

    public static LocalDate[] defaultRangeFor(Granularity granularity, LocalDate today) {
        LocalDate ref = today != null ? today : LocalDate.now(AdminUxFormatter.VN_ZONE);
        if (granularity == Granularity.WEEK) {
            LocalDate start = ref.minusWeeks(5).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            return new LocalDate[] {start, ref};
        }
        return new LocalDate[] {ref.minusDays(13), ref};
    }

    /**
     * Chuyển danh sách chi nhánh thành các cột so sánh giờ công (gồm từng chi nhánh và tổng nếu có > 1 chi nhánh).
     */
    public static List<Bucket> fromBranches(List<AdminPlatformApi.BranchWorkHoursDto> branches) {
        List<Bucket> list = new ArrayList<>();
        if (branches == null || branches.isEmpty()) return list;

        int sumWorked = 0;
        int sumReg = 0;
        int sumOt = 0;
        int sumNight = 0;
        int sumShifts = 0;
        for (AdminPlatformApi.BranchWorkHoursDto b : branches) {
            if (b == null) continue;
            sumWorked += Math.max(0, b.workedMinutes);
            sumReg += Math.max(0, b.regularMinutes);
            sumOt += Math.max(0, b.otMinutes);
            sumNight += Math.max(0, b.nightMinutes);
            sumShifts += Math.max(0, b.completedShifts);
        }

        if (branches.size() > 1) {
            list.add(
                    new Bucket(
                            "ALL",
                            "Tổng\nchuỗi",
                            "Tổng toàn bộ " + branches.size() + " chi nhánh",
                            sumWorked,
                            sumReg,
                            sumOt,
                            sumNight,
                            sumShifts));
        }

        for (AdminPlatformApi.BranchWorkHoursDto b : branches) {
            if (b == null) continue;
            list.add(
                    new Bucket(
                            b.branchId != null ? b.branchId : b.branchName,
                            shortenBranchLabel(b.branchName),
                            b.branchName + " (" + b.staffCount + " nhân sự)",
                            Math.max(0, b.workedMinutes),
                            Math.max(0, b.regularMinutes),
                            Math.max(0, b.otMinutes),
                            Math.max(0, b.nightMinutes),
                            Math.max(0, b.completedShifts)));
        }
        return list;
    }

    /**
     * Tổng hợp chuỗi giờ công theo Ngày hoặc Tuần (ISO week) trong khoảng [from, to].
     */
    public static List<Bucket> aggregateByTime(
            List<AdminPlatformApi.DailyWorkHoursPointDto> series,
            Granularity granularity) {
        List<AdminPlatformApi.DailyWorkHoursPointDto> sorted = new ArrayList<>();
        if (series != null) {
            for (AdminPlatformApi.DailyWorkHoursPointDto p : series) {
                if (p != null && p.date != null && !p.date.trim().isEmpty()) {
                    sorted.add(p);
                }
            }
            sorted.sort(Comparator.comparing(p -> p.date));
        }

        Map<String, Acc> map = new LinkedHashMap<>();
        for (AdminPlatformApi.DailyWorkHoursPointDto p : sorted) {
            LocalDate date;
            try {
                date = LocalDate.parse(p.date.trim());
            } catch (Exception ex) {
                continue;
            }
            String key;
            String label;
            String detailTitle;
            if (granularity == Granularity.WEEK) {
                LocalDate mon = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                LocalDate sun = mon.plusDays(6);
                int isoWeek = date.get(WeekFields.ISO.weekOfWeekBasedYear());
                int isoYear = date.get(WeekFields.ISO.weekBasedYear());
                key = isoYear + "-W" + String.format(Locale.ROOT, "%02d", isoWeek);
                label = "T" + isoWeek + "\n" + DD_MM.format(mon);
                detailTitle =
                        "Tuần " + isoWeek + " (" + DD_MM.format(mon) + " – " + DD_MM.format(sun) + ")";
            } else {
                key = date.toString();
                label = DD_MM.format(date);
                detailTitle = "Ngày " + DD_MM_YYYY.format(date);
            }

            Acc a = map.computeIfAbsent(key, k -> new Acc(label, detailTitle));
            a.totalMin += Math.max(0, p.workedMinutes);
            a.regMin += Math.max(0, p.regularMinutes);
            a.otMin += Math.max(0, p.otMinutes);
            a.nightMin += Math.max(0, p.nightMinutes);
            a.shifts += Math.max(0, p.shiftCount);
        }

        List<Bucket> out = new ArrayList<>(map.size());
        for (Map.Entry<String, Acc> e : map.entrySet()) {
            Acc a = e.getValue();
            out.add(
                    new Bucket(
                            e.getKey(),
                            a.label,
                            a.detailTitle,
                            a.totalMin,
                            a.regMin,
                            a.otMin,
                            a.nightMin,
                            a.shifts));
        }
        return out;
    }

    public static String formatHoursCompact(int minutes) {
        if (minutes <= 0) return "0h";
        double hours = minutes / 60.0;
        if (Math.abs(hours - Math.round(hours)) < 0.05) {
            return Math.round(hours) + "h";
        }
        return String.format(Locale.US, "%.1fh", hours);
    }

    private static String shortenBranchLabel(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "Chi nhánh";
        String clean = raw.trim().replace("Chi nhánh ", "CN ").replace("Chi Nhánh ", "CN ");
        if (clean.length() <= 10) return clean;
        int space = clean.indexOf(' ', 4);
        if (space > 0 && space < clean.length() - 1) {
            return clean.substring(0, space) + "\n" + clean.substring(space + 1);
        }
        return clean.substring(0, 10);
    }

    private static final class Acc {
        final String label;
        final String detailTitle;
        int totalMin;
        int regMin;
        int otMin;
        int nightMin;
        int shifts;

        Acc(String label, String detailTitle) {
            this.label = label;
            this.detailTitle = detailTitle;
        }
    }
}
