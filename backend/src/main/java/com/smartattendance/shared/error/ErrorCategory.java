package com.smartattendance.shared.error;

/**
 * Protocol-agnostic error categories (REQ-ERR-01, REQ-ERR-04, backend-architecture §21.1).
 */
public enum ErrorCategory {
    VALIDATION,
    UNAUTHORIZED,
    FORBIDDEN,
    NOT_FOUND,
    CONFLICT,
    BUSINESS_RULE,
    INFRASTRUCTURE
}
