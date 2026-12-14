package com.smartattendance.modules.audit_notifications.internal.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditRecordTest {

    @Test
    void redactsSensitiveKeysAndPreservesSafeFields() {
        AuditRecord record = AuditRecord.create(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "USER_LOGIN",
                "USER",
                "u-1",
                "SUCCESS",
                Map.of(
                        "password", "secret123",
                        "refreshToken", "sa_rt_abc",
                        "faceEmbedding", "[0.1,0.2]",
                        "authorization", "Bearer xyz",
                        "platform", "MOBILE"
                ),
                Instant.parse("2026-12-13T08:00:00Z")
        );

        assertThat(record.context()).containsEntry("password", "[REDACTED]");
        assertThat(record.context()).containsEntry("refreshToken", "[REDACTED]");
        assertThat(record.context()).containsEntry("faceEmbedding", "[REDACTED]");
        assertThat(record.context()).containsEntry("authorization", "[REDACTED]");
        assertThat(record.context()).containsEntry("platform", "MOBILE");
        assertThatThrownBy(() -> record.context().put("hack", "1"))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
