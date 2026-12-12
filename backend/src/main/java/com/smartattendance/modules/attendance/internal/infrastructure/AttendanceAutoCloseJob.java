package com.smartattendance.modules.attendance.internal.infrastructure;

import com.smartattendance.modules.attendance.contracts.AttendanceContextPort;
import com.smartattendance.modules.attendance.internal.application.AttendanceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.Optional;
import java.util.UUID;

final class AttendanceAutoCloseJob {
    private static final Logger LOG = LoggerFactory.getLogger(AttendanceAutoCloseJob.class);
    private final Optional<AttendanceContextPort> context;
    private final AttendanceService attendance;

    AttendanceAutoCloseJob(Optional<AttendanceContextPort> context, AttendanceService attendance) {
        this.context = context;
        this.attendance = attendance;
    }

    @Scheduled(fixedDelayString = "${app.attendance.auto-close-interval-ms:60000}")
    void run() {
        if (context.isEmpty()) {
            return;
        }
        for (UUID tenant : context.get().tenantsForAutoClose()) {
            try {
                attendance.autoClose(tenant);
            } catch (RuntimeException failure) {
                LOG.atError().addKeyValue("runId", UUID.randomUUID()).log("Attendance auto-close batch failed");
            }
        }
    }
}
