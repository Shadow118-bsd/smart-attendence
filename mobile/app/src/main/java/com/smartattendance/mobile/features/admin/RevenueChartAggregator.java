package com.smartattendance.mobile.features.admin;

import com.smartattendance.mobile.core.network.AdminPlatformApi;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
 * Bộ tổng hợp chuỗi doanh thu theo Ngày / Tuần / Quý bằng Java thuần (0 thư viện ngoài),
 * dùng trực tiếp cho biểu đồ Canvas trên Android và có unit test độc lập.
 */
public final class RevenueChartAggregator {

    public enum Granularity {
        DAY,
        WEEK,
        QUARTER
    }

    public static final class Bucket {
        public final String key;
        public final String label;
        public final String detailTitle;
        public final BigDecimal totalRevenue;
        public final BigDecimal lockedRevenue;
        public final BigDecimal openRevenue;
        public final int orderCount;

        public Bucket(
                String key,
                String label,
                String detailTitle,
                BigDecimal totalRevenue,
                BigDecimal lockedRevenue,
                BigDecimal openRevenue,
                int orderCount) {
            this.key = key;
            this.label = label;
            this.detailTitle = detailTitle;
            this.totalRevenue = totalRevenue;
            this.lockedRevenue = lockedRevenue;
            this.openRevenue = openRevenue;
            this.orderCount = orderCount;
        }
    }

    private static final DateTimeFormatter DD_MM = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);
    private static final DateTimeFormatter DD_MM_YYYY = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT);

    private RevenueChartAggregator() {}

    /**
     * Khoảng thời gian mặc định khi người dùng chuyển chế độ xem Ngày / Tuần / Quý.
     */
    public static LocalDate[] defaultRangeFor(Granularity granularity, LocalDate today) {
        LocalDate ref = today != null ? today : LocalDate.now(AdminUxFormatter.VN_ZONE);
        if (granularity == Granularity.WEEK) {
            LocalDate start = ref.minusWeeks(7).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            return new LocalDate[] {start, ref};
        }
        if (granularity == Granularity.QUARTER) {
            LocalDate start = LocalDate.of(ref.getYear(), 1, 1);
            LocalDate end = LocalDate.of(ref.getYear(), 12, 31);
            return new LocalDate[] {start, end};
        }
        return new LocalDate[] {ref.minusDays(29), ref};
    }

    public static List<Bucket> aggregate(
            List<AdminPlatformApi.DailySeriesPointDto> series,
            Granularity granularity,
            LocalDate from,
            LocalDate to) {
        List<AdminPlatformApi.DailySeriesPointDto> sorted = new ArrayList<>();
        if (series != null) {
            for (AdminPlatformApi.DailySeriesPointDto p : series) {
                if (p != null && p.date != null && !p.date.trim().isEmpty()) {
                    sorted.add(p);
                }
            }
            sorted.sort(Comparator.comparing(p -> p.date));
        }

        Map<String, Acc> map = new LinkedHashMap<>();

        // Pre-seed all quarters inside [from, to] so quarterly comparison always shows Q1..Q4 cleanly.
        if (granularity == Granularity.QUARTER && from != null && to != null && !from.isAfter(to)) {
            int startYear = from.getYear();
            int startQ = (from.getMonthValue() - 1) / 3 + 1;
            int endYear = to.getYear();
            int endQ = (to.getMonthValue() - 1) / 3 + 1;
            int y = startYear;
            int q = startQ;
            int guard = 0;
            while ((y < endYear || (y == endYear && q <= endQ)) && guard < 20) {
                String key = y + "-Q" + q;
                String shortYear = String.valueOf(y % 100);
                if (shortYear.length() == 1) shortYear = "0" + shortYear;
                map.put(key, new Acc("Q" + q + "/" + shortYear, "Quý " + q + "/" + y));
                q++;
                if (q > 4) {
                    q = 1;
                    y++;
                }
                guard++;
            }
        }

        for (AdminPlatformApi.DailySeriesPointDto p : sorted) {
            LocalDate date;
            try {
                date = LocalDate.parse(p.date.trim());
            } catch (Exception ex) {
                continue;
            }
            BigDecimal total = safe(p.totalRevenue);
            BigDecimal locked = safe(p.lockedRevenue);
            BigDecimal open = safe(p.openRevenue);

            String key;
            String label;
            String detailTitle;

            if (granularity == Granularity.WEEK) {
                LocalDate monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                LocalDate sunday = monday.plusDays(6);
                int isoWeek = date.get(WeekFields.ISO.weekOfWeekBasedYear());
                int isoYear = date.get(WeekFields.ISO.weekBasedYear());
                key = isoYear + "-W" + String.format(Locale.ROOT, "%02d", isoWeek);
                label = "T" + isoWeek + "\n" + DD_MM.format(monday);
                detailTitle =
                        "Tuần "
                                + isoWeek
                                + " ("
                                + DD_MM.format(monday)
                                + " – "
                                + DD_MM.format(sunday)
                                + ")";
            } else if (granularity == Granularity.QUARTER) {
                int q = (date.getMonthValue() - 1) / 3 + 1;
                key = date.getYear() + "-Q" + q;
                String shortYear = String.format(Locale.ROOT, "%02d", date.getYear() % 100);
                label = "Q" + q + "/" + shortYear;
                detailTitle = "Quý " + q + "/" + date.getYear();
            } else {
                key = date.toString();
                label = DD_MM.format(date);
                detailTitle = "Ngày " + DD_MM_YYYY.format(date);
            }

            Acc acc = map.computeIfAbsent(key, k -> new Acc(label, detailTitle));
            acc.total = acc.total.add(total);
            acc.locked = acc.locked.add(locked);
            acc.open = acc.open.add(open);
            acc.orders += Math.max(0, p.orderCount);
        }

        List<Bucket> result = new ArrayList<>(map.size());
        for (Map.Entry<String, Acc> entry : map.entrySet()) {
            Acc a = entry.getValue();
            result.add(new Bucket(entry.getKey(), a.label, a.detailTitle, a.total, a.locked, a.open, a.orders));
        }
        return result;
    }

    public static String formatCompactVnd(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return "0";
        }
        BigDecimal billion = BigDecimal.valueOf(1_000_000_000L);
        BigDecimal million = BigDecimal.valueOf(1_000_000L);
        BigDecimal thousand = BigDecimal.valueOf(1_000L);
        if (amount.compareTo(billion) >= 0) {
            return stripZero(amount.divide(billion, 1, RoundingMode.HALF_UP)) + "tỷ";
        }
        if (amount.compareTo(million) >= 0) {
            return stripZero(amount.divide(million, 1, RoundingMode.HALF_UP)) + "tr";
        }
        if (amount.compareTo(thousand) >= 0) {
            return stripZero(amount.divide(thousand, 0, RoundingMode.HALF_UP)) + "k";
        }
        return amount.setScale(0, RoundingMode.HALF_UP).toPlainString();
    }

    private static String stripZero(BigDecimal val) {
        String s = val.toPlainString();
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }

    private static BigDecimal safe(BigDecimal val) {
        return val != null ? val : BigDecimal.ZERO;
    }

    private static final class Acc {
        final String label;
        final String detailTitle;
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal locked = BigDecimal.ZERO;
        BigDecimal open = BigDecimal.ZERO;
        int orders = 0;

        Acc(String label, String detailTitle) {
            this.label = label;
            this.detailTitle = detailTitle;
        }
    }
}
