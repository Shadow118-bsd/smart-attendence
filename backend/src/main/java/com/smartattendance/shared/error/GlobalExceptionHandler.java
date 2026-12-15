package com.smartattendance.shared.error;

import com.smartattendance.shared.ApiEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Centralized error envelope handler scoped to Member 2 packages so Member 3's
 * BiometricErrors & AttendanceErrors remain completely unaffected (REQ-ERR-01..04).
 */
@RestControllerAdvice(basePackages = {
        "com.smartattendance.modules.identity_tenant",
        "com.smartattendance.modules.scheduling",
        "com.smartattendance.modules.requests_approvals",
        "com.smartattendance.modules.audit_notifications",
        "com.smartattendance.modules.cafe_revenue",
        "com.smartattendance.integration"
})
@Order(Ordered.LOWEST_PRECEDENCE)
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String MODE = "live";

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ApiEnvelope<Void>> handleAppException(AppException ex) {
        return ResponseEntity.status(mapStatus(ex.getCategory()))
                .body(ApiEnvelope.fail(ex.getErrorCode(), ex.getMessage(), ex.isRetryable(), ex.getDetails(), MODE));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiEnvelope<Void>> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, Object> fields = new LinkedHashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            fields.put(fe.getField(), fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "invalid");
        }
        return ResponseEntity.badRequest()
                .body(ApiEnvelope.fail("INVALID_REQUEST", "Dữ liệu đầu vào không hợp lệ.", false, fields, MODE));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiEnvelope<Void>> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest()
                .body(ApiEnvelope.fail("INVALID_REQUEST", "Định dạng dữ liệu đầu vào không hợp lệ.", false, Map.of(), MODE));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiEnvelope<Void>> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiEnvelope.fail("FORBIDDEN", "Tài khoản không có quyền thực hiện thao tác này.", false, Map.of(), MODE));
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ApiEnvelope<Void>> handleOptimisticLock(OptimisticLockingFailureException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiEnvelope.fail(
                        "OPTIMISTIC_LOCK_CONFLICT",
                        "Dữ liệu vừa được người khác cập nhật, vui lòng tải lại.",
                        false, Map.of(), MODE
                ));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiEnvelope<Void>> handleDataIntegrity(DataIntegrityViolationException ex) {
        log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiEnvelope.fail("DATA_CONFLICT", "Dữ liệu bị trùng lặp hoặc vi phạm ràng buộc hệ thống.", false, Map.of(), MODE));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiEnvelope<Void>> handleUnexpected(Exception ex) {
        log.error("Unhandled server exception", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiEnvelope.fail("INTERNAL_ERROR", "Đã xảy ra lỗi hệ thống. Vui lòng thử lại sau.", true, Map.of(), MODE));
    }

    private HttpStatus mapStatus(ErrorCategory category) {
        return switch (category) {
            case VALIDATION -> HttpStatus.BAD_REQUEST;
            case UNAUTHORIZED -> HttpStatus.UNAUTHORIZED;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
            case BUSINESS_RULE -> HttpStatus.UNPROCESSABLE_ENTITY;
            case INFRASTRUCTURE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
    }
}
