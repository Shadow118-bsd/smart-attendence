package com.smartattendance.mobile;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.MobileExtendedApi;
import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.features.admin.AdminApiErrorParser;
import com.smartattendance.mobile.features.attendance.AttendanceCorrectionActivity;
import com.smartattendance.mobile.features.attendance.AttendanceCorrectionRepository;
import com.smartattendance.mobile.features.requests.RequestDateRangeParser;
import com.smartattendance.mobile.features.shifts.WeeklyCalendarHelper;

import org.junit.Test;

import java.lang.reflect.Type;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests kiểm chứng chuẩn hóa Contract M1 <-> M2/M3 thật & thay thế Data Stub
 * (FR-002, FR-003, FR-005).
 */
public class Member1LiveIntegrationTest {

    private final Gson gson = new Gson();

    @Test
    public void requestDateRangeParser_parsesDdMmYyyyAndRejectsInvalidRanges() {
        RequestDateRangeParser.ParsedRange range =
                RequestDateRangeParser.parseRange(
                        "17/12/2026", "19/12/2026", ZoneOffset.ofHours(7));
        assertEquals("2026-12-17T08:00+07:00", range.startAtIso);
        assertEquals("2026-12-19T17:30+07:00", range.endAtIso);

        RequestDateRangeParser.ParsedRange single =
                RequestDateRangeParser.parseRange("2026-12-20", "", ZoneOffset.ofHours(7));
        assertEquals(LocalDate.of(2026, 12, 20), single.fromDate);
        assertEquals(LocalDate.of(2026, 12, 20), single.toDate);

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        RequestDateRangeParser.parseRange(
                                "20/12/2026", "19/12/2026", ZoneOffset.ofHours(7)));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        RequestDateRangeParser.parseRange(
                                "31/02/2026", "01/03/2026", ZoneOffset.ofHours(7)));
    }

    @Test
    public void weeklyCalendarHelper_computesDynamicWeekAcrossYearBoundary() {
        // 2026-12-30 is Wednesday -> week runs Mon 28/12/2026 .. Sun 03/01/2027
        LocalDate ref = LocalDate.of(2026, 12, 30);
        assertEquals(2, WeeklyCalendarHelper.dayIndexOfWeek(ref));
        assertArrayEquals(
                new String[] {"28", "29", "30", "31", "01", "02", "03"},
                WeeklyCalendarHelper.weekDateNumbers(ref));
        assertEquals("03/01", WeeklyCalendarHelper.formatDayMonth(ref, 6));
    }

    @Test
    public void correctionValidation_enforces48hLateReasonAndSupplementRules() {
        assertNull(AttendanceCorrectionRepository.validateLateSubmission(null, ""));
        assertNull(AttendanceCorrectionRepository.validateLateSubmission(12, ""));
        assertNotNull(AttendanceCorrectionRepository.validateLateSubmission(0, "   "));
        assertNull(
                AttendanceCorrectionRepository.validateLateSubmission(
                        0, "Bị ốm nằm viện không vào app kịp"));

        assertNotNull(
                AttendanceCorrectionRepository.validateSupplementInput(null, null, null, null));
        assertNotNull(
                AttendanceCorrectionRepository.validateSupplementInput(
                        "2026-12-17T08:00:00Z", null, "2026-12-17T08:00:00Z", null));
        assertNull(
                AttendanceCorrectionRepository.validateSupplementInput(
                        null, "2026-12-17T17:00:00Z", "2026-12-17T08:00:00Z", null));
    }

    @Test
    public void liveBackendDtos_parseCorrectionSubmissionReviewEvidenceAndNullableViolations() {
        String subJson =
                "{\"success\":true,\"data\":{\"correctionId\":\"11111111-1111-1111-1111-111111111111\",\"status\":\"PENDING\"}}";
        Type subType = new TypeToken<ApiEnvelope<Slice3Api.CorrectionSubmissionDto>>() {}.getType();
        ApiEnvelope<Slice3Api.CorrectionSubmissionDto> subEnv = gson.fromJson(subJson, subType);
        assertTrue(subEnv.success);
        assertEquals("11111111-1111-1111-1111-111111111111", subEnv.data.correctionId);
        assertEquals("PENDING", subEnv.data.status);

        String reviewJson =
                "{\"success\":true,\"data\":{\"id\":\"11111111-1111-1111-1111-111111111111\","
                        + "\"shift\":\"22222222-2222-2222-2222-222222222222\",\"status\":\"PENDING\","
                        + "\"version\":2,\"supplementRequested\":true,"
                        + "\"proposedCheckIn\":\"2026-12-17T01:00:00Z\",\"proposedCheckOut\":null,"
                        + "\"reason\":\"Quên ra ca\",\"evidenceIds\":[\"33333333-3333-3333-3333-333333333333\"]}}";
        Type reviewType = new TypeToken<ApiEnvelope<Slice3Api.CorrectionReviewDto>>() {}.getType();
        ApiEnvelope<Slice3Api.CorrectionReviewDto> reviewEnv = gson.fromJson(reviewJson, reviewType);
        assertTrue(reviewEnv.data.supplementRequested);
        assertEquals(2L, reviewEnv.data.version);
        assertEquals(1, reviewEnv.data.evidenceIds.size());

        String violationJson =
                "{\"success\":true,\"data\":[{\"id\":\"v1\",\"workShiftId\":\"22222222-2222-2222-2222-222222222222\","
                        + "\"code\":\"MISSING_CHECKOUT\",\"title\":\"Thiếu giờ ra ca\","
                        + "\"shiftDateLabel\":\"17/12/2026\",\"awayWindow\":null,"
                        + "\"awayMinutes\":null,\"remainingHoursToAppeal\":36}]}";
        Type vioType =
                new TypeToken<ApiEnvelope<List<MobileExtendedApi.ViolationDto>>>() {}.getType();
        ApiEnvelope<List<MobileExtendedApi.ViolationDto>> vioEnv =
                gson.fromJson(violationJson, vioType);
        MobileExtendedApi.ViolationDto v = vioEnv.data.get(0);
        assertEquals("22222222-2222-2222-2222-222222222222", v.workShiftId);
        assertNull(v.awayMinutes);
        assertEquals(Integer.valueOf(36), v.remainingHoursToAppeal);
        String detail = AttendanceCorrectionActivity.formatViolationDetail(v);
        assertFalse(detail.contains("null"));
        assertTrue(detail.contains("17/12/2026"));
    }

    @Test
    public void adminApiErrorParser_extractsErrorCodeAndMessage() {
        String raw =
                "{\"success\":false,\"error\":{\"code\":\"DEVICE_MISMATCH\","
                        + "\"message\":\"Tài khoản đã liên kết thiết bị khác.\"}}";
        assertEquals("DEVICE_MISMATCH", AdminApiErrorParser.extractCodeFromJson(raw));
        assertEquals(
                "Tài khoản đã liên kết thiết bị khác.", AdminApiErrorParser.extractFromJson(raw));
        assertNull(AdminApiErrorParser.extractCodeFromJson("not-json"));
    }
}
