package com.smartattendance.shared;

import org.slf4j.MDC;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record ApiEnvelope<T>(
        boolean success,
        T data,
        ApiError error,
        Map<String, Object> meta
) {
    public record ApiError(String code, String message, boolean retryable, Map<String, Object> details) {}

    public static <T> ApiEnvelope<T> ok(T data, String mode) {
        return new ApiEnvelope<>(
                true,
                data,
                null,
                Map.of(
                        "requestId", currentRequestId(),
                        "serverTime", Instant.now().toString(),
                        "mode", mode
                )
        );
    }

    public static <T> ApiEnvelope<T> fail(String code, String message, boolean retryable, Map<String, Object> details, String mode) {
        return new ApiEnvelope<>(
                false,
                null,
                new ApiError(code, message, retryable, details == null ? Map.of() : details),
                Map.of(
                        "requestId", currentRequestId(),
                        "serverTime", Instant.now().toString(),
                        "mode", mode
                )
        );
    }

    private static String currentRequestId() {
        String mdcId = MDC.get("requestId");
        return (mdcId != null && !mdcId.isBlank()) ? mdcId : UUID.randomUUID().toString();
    }
}
