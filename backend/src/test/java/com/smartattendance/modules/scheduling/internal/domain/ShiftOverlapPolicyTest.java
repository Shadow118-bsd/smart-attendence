package com.smartattendance.modules.scheduling.internal.domain;

import com.smartattendance.modules.scheduling.internal.domain.SchedulingModels.WorkShift;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ShiftOverlapPolicyTest {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    private static WorkShift shift(String startIso, String endIso, String status) {
        return new WorkShift(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null,
                Instant.parse(startIso), Instant.parse(endIso), status, 0L, Instant.now()
        );
    }

    @Test
    void detectsOverlapsAndIgnoresCancelledShifts() {
        WorkShift morning = shift("2026-12-01T00:00:00Z", "2026-12-01T04:00:00Z", "SCHEDULED");
        WorkShift cancelled = shift("2026-12-01T05:00:00Z", "2026-12-01T09:00:00Z", "CANCELLED");

        assertThat(ShiftOverlapPolicy.hasOverlap(
                Instant.parse("2026-12-01T03:30:00Z"), Instant.parse("2026-12-01T07:00:00Z"), List.of(morning)
        )).isTrue();
        assertThat(ShiftOverlapPolicy.hasOverlap(
                Instant.parse("2026-12-01T05:30:00Z"), Instant.parse("2026-12-01T08:00:00Z"), List.of(cancelled)
        )).isFalse();
    }

    @Test
    void permitsSameDayCafeSplitShiftWhileBlockingNightClopening() {
        // Cafe split shift: 07:00-11:00 VN (00:00-04:00Z) and 18:00-22:00 VN (11:00-15:00Z) -> 7h same-day gap OK
        WorkShift splitMorning = shift("2026-12-01T00:00:00Z", "2026-12-01T04:00:00Z", "SCHEDULED");
        assertThat(ShiftOverlapPolicy.violatesClopeningGuard(
                Instant.parse("2026-12-01T11:00:00Z"), Instant.parse("2026-12-01T15:00:00Z"),
                List.of(splitMorning), VN
        )).isFalse();

        // Night shift 22:00-06:00 VN (15:00Z -> 23:00Z) followed by 09:00-13:00 VN (02:00Z -> 06:00Z next day) = 3h rest -> BLOCKED
        WorkShift night = shift("2026-12-01T15:00:00Z", "2026-12-01T23:00:00Z", "SCHEDULED");
        assertThat(ShiftOverlapPolicy.violatesClopeningGuard(
                Instant.parse("2026-12-02T02:00:00Z"), Instant.parse("2026-12-02T06:00:00Z"),
                List.of(night), VN
        )).isTrue();

        // Same night shift followed by 15:00-19:00 VN (08:00Z -> 12:00Z) = 9h rest -> ALLOWED
        assertThat(ShiftOverlapPolicy.violatesClopeningGuard(
                Instant.parse("2026-12-02T08:00:00Z"), Instant.parse("2026-12-02T12:00:00Z"),
                List.of(night), VN
        )).isFalse();
    }

    @Test
    void resolvesFixedBreakAcrossNormalAndMidnightShifts() {
        // Normal office shift 08:00-17:30 VN with 12:00-13:30 break
        var dayBreak = ShiftOverlapPolicy.resolveFixedBreak(
                Instant.parse("2026-12-01T01:00:00Z"), Instant.parse("2026-12-01T10:30:00Z"),
                LocalTime.of(12, 0), LocalTime.of(13, 30), VN
        );
        assertThat(dayBreak).isNotNull();
        assertThat(dayBreak.startsAt()).isEqualTo(Instant.parse("2026-12-01T05:00:00Z"));
        assertThat(dayBreak.endsAt()).isEqualTo(Instant.parse("2026-12-01T06:30:00Z"));

        // Overnight shift 22:00-06:00 VN with 02:00-02:30 break next day
        var nightBreak = ShiftOverlapPolicy.resolveFixedBreak(
                Instant.parse("2026-12-01T15:00:00Z"), Instant.parse("2026-12-01T23:00:00Z"),
                LocalTime.of(2, 0), LocalTime.of(2, 30), VN
        );
        assertThat(nightBreak).isNotNull();
        assertThat(nightBreak.startsAt()).isEqualTo(Instant.parse("2026-12-01T19:00:00Z"));
        assertThat(nightBreak.endsAt()).isEqualTo(Instant.parse("2026-12-01T19:30:00Z"));
    }
}
