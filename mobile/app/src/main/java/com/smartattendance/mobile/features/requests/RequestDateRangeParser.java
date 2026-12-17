package com.smartattendance.mobile.features.requests;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

/**
 * Chuẩn hóa chuyển đổi ngày nhập trên UI (dd/MM/yyyy hoặc yyyy-MM-dd) sang ISO-8601 gửi Backend
 * POST /api/v1/requests (Implements: FR-005).
 */
public final class RequestDateRangeParser {

    public static final DateTimeFormatter DISPLAY_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter ISO_DATE_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

    private RequestDateRangeParser() {}

    public static final class ParsedRange {
        public final String startAtIso;
        public final String endAtIso;
        public final LocalDate fromDate;
        public final LocalDate toDate;

        public ParsedRange(String startAtIso, String endAtIso, LocalDate fromDate, LocalDate toDate) {
            this.startAtIso = startAtIso;
            this.endAtIso = endAtIso;
            this.fromDate = fromDate;
            this.toDate = toDate;
        }
    }

    public static String formatDisplay(LocalDate date) {
        return date == null ? "" : DISPLAY_FORMAT.format(date);
    }

    public static LocalDate parseDate(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        try {
            return LocalDate.parse(trimmed, DISPLAY_FORMAT);
        } catch (DateTimeParseException ignored) {
            try {
                return LocalDate.parse(trimmed, ISO_DATE_FORMAT);
            } catch (DateTimeParseException ignoredAgain) {
                return null;
            }
        }
    }

    public static ParsedRange parseRange(String fromRaw, String toRaw, ZoneId zone) {
        LocalDate from = parseDate(fromRaw);
        if (from == null) {
            throw new IllegalArgumentException("Ngày bắt đầu không hợp lệ (định dạng dd/MM/yyyy).");
        }
        LocalDate to =
                (toRaw == null || toRaw.trim().isEmpty()) ? from : parseDate(toRaw);
        if (to == null) {
            throw new IllegalArgumentException("Ngày kết thúc không hợp lệ (định dạng dd/MM/yyyy).");
        }
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("Ngày kết thúc phải sau hoặc bằng ngày bắt đầu.");
        }
        ZoneId resolvedZone = zone != null ? zone : ZoneId.systemDefault();
        String startIso = from.atTime(LocalTime.of(8, 0)).atZone(resolvedZone).toOffsetDateTime().toString();
        String endIso = to.atTime(LocalTime.of(17, 30)).atZone(resolvedZone).toOffsetDateTime().toString();
        return new ParsedRange(startIso, endIso, from, to);
    }
}
