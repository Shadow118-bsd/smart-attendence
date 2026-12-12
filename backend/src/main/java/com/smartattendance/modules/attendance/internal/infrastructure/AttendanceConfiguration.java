package com.smartattendance.modules.attendance.internal.infrastructure;

import com.smartattendance.modules.attendance.contracts.AttendanceContextPort;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionWorkflow;
import com.smartattendance.modules.attendance.internal.application.AttendanceCorrections;
import com.smartattendance.modules.attendance.internal.application.AttendanceService;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort;
import com.smartattendance.modules.biometrics.contracts.BiometricVerificationPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

@Configuration(proxyBeanMethods = false)
@Profile("!dev-stub")
@ConditionalOnProperty(name = "app.biometrics.enabled", havingValue = "true")
@EnableScheduling
class AttendanceConfiguration {
    @Bean
    AttendanceCorrections attendanceCorrections(JdbcTemplate jdbc, Optional<BiometricPlatformPort> platform,
                                                Optional<AttendanceContextPort> context,
                                                Optional<AttendanceCorrectionWorkflow> workflow) {
        return new AttendanceCorrections(new JdbcCorrectionsLedger(jdbc), new JdbcAttendanceLedger(jdbc),
                platform, context, workflow, Clock.systemUTC());
    }

    @Bean
    AttendanceService attendanceService(JdbcTemplate jdbc, Optional<BiometricPlatformPort> platform,
                                        Optional<AttendanceContextPort> context, BiometricVerificationPort verification,
                                        @Value("${app.attendance.auto-close-grace-minutes:0}") int graceMinutes) {
        if (graceMinutes < 0 || graceMinutes > 1_440) {
            throw new IllegalStateException("Invalid attendance auto-close grace period");
        }
        return new AttendanceService(new JdbcAttendanceLedger(jdbc), platform, context, verification, Clock.systemUTC(),
                Duration.ofMinutes(graceMinutes));
    }

    @Bean
    AttendanceAutoCloseJob attendanceAutoCloseJob(Optional<BiometricPlatformPort> platform,
                                                  Optional<AttendanceContextPort> context, AttendanceService attendance) {
        return new AttendanceAutoCloseJob(platform.isPresent() ? context : Optional.empty(), attendance);
    }
}
