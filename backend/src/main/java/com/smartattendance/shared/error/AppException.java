package com.smartattendance.shared.error;

import java.util.Collections;
import java.util.Map;

/**
 * Protocol-agnostic core exception carrying ErrorCategory + stable errorCode (REQ-ERR-01, REQ-ERR-04).
 */
public class AppException extends RuntimeException {

    private final String errorCode;
    private final ErrorCategory category;
    private final boolean retryable;
    private final Map<String, Object> details;

    public AppException(
            String errorCode,
            String message,
            ErrorCategory category,
            boolean retryable,
            Map<String, Object> details
    ) {
        super(message);
        this.errorCode = errorCode;
        this.category = category;
        this.retryable = retryable;
        this.details = details == null ? Map.of() : Collections.unmodifiableMap(details);
    }

    public String getErrorCode() { return errorCode; }
    public ErrorCategory getCategory() { return category; }
    public boolean isRetryable() { return retryable; }
    public Map<String, Object> getDetails() { return details; }

    public static AppException badRequest(String code, String message) {
        return new AppException(code, message, ErrorCategory.VALIDATION, false, Map.of());
    }

    public static AppException unauthorized(String code, String message) {
        return new AppException(code, message, ErrorCategory.UNAUTHORIZED, false, Map.of());
    }

    public static AppException forbidden(String code, String message) {
        return new AppException(code, message, ErrorCategory.FORBIDDEN, false, Map.of());
    }

    public static AppException forbidden(String code, String message, Map<String, Object> details) {
        return new AppException(code, message, ErrorCategory.FORBIDDEN, false, details);
    }

    public static AppException notFound(String code, String message) {
        return new AppException(code, message, ErrorCategory.NOT_FOUND, false, Map.of());
    }

    public static AppException conflict(String code, String message) {
        return new AppException(code, message, ErrorCategory.CONFLICT, false, Map.of());
    }

    public static AppException conflict(String code, String message, Map<String, Object> details) {
        return new AppException(code, message, ErrorCategory.CONFLICT, false, details);
    }

    public static AppException unprocessable(String code, String message) {
        return new AppException(code, message, ErrorCategory.BUSINESS_RULE, false, Map.of());
    }

    public static AppException serviceUnavailable(String code, String message) {
        return new AppException(code, message, ErrorCategory.INFRASTRUCTURE, true, Map.of());
    }
}
