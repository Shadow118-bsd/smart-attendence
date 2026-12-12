package com.smartattendance.modules.biometrics.internal.presentation;

import com.smartattendance.modules.biometrics.contracts.BiometricFailure;
import com.smartattendance.shared.ApiEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.transaction.TransactionException;

import java.util.Map;

@RestControllerAdvice(basePackages = {"com.smartattendance.modules.biometrics.internal.presentation",
        "com.smartattendance.modules.attendance.internal.presentation"})
class BiometricErrors {
    private static final Logger LOG = LoggerFactory.getLogger(BiometricErrors.class);
    @ExceptionHandler(BiometricFailure.class)
    ResponseEntity<ApiEnvelope<Void>> biometricFailure(BiometricFailure failure) {
        HttpStatus status = switch (failure.code()) {
            case AUTHENTICATION_REQUIRED -> HttpStatus.UNAUTHORIZED;
            case INVALID_REQUEST -> HttpStatus.BAD_REQUEST;
            case DEVICE_MISMATCH, FORBIDDEN -> HttpStatus.FORBIDDEN;
            case FACE_ALREADY_ENROLLED, IDEMPOTENCY_CONFLICT, CAPTURE_ALREADY_USED -> HttpStatus.CONFLICT;
            case INVALID_FACE_EVIDENCE, FACE_PROFILE_REQUIRED, FACE_MODEL_MISMATCH, FACE_NOT_MATCHED ->
                    HttpStatus.UNPROCESSABLE_ENTITY;
            case SERVICE_UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        String message = switch (failure.code()) {
            case AUTHENTICATION_REQUIRED -> "Vui lòng đăng nhập lại.";
            case INVALID_REQUEST -> "Yêu cầu chưa đầy đủ hoặc sai định dạng.";
            case DEVICE_MISMATCH -> "Thiết bị chưa được liên kết hoặc đã bị thu hồi.";
            case FORBIDDEN -> "Bạn không có quyền thực hiện thao tác này.";
            case FACE_ALREADY_ENROLLED -> "Bạn cần được duyệt trước khi đăng ký lại khuôn mặt.";
            case IDEMPOTENCY_CONFLICT, CAPTURE_ALREADY_USED -> "Mã yêu cầu hoặc lượt quét đã được sử dụng.";
            case INVALID_FACE_EVIDENCE -> "Lượt quét khuôn mặt chưa hợp lệ.";
            case FACE_PROFILE_REQUIRED -> "Vui lòng đăng ký khuôn mặt trước khi chấm công.";
            case FACE_MODEL_MISMATCH -> "Mẫu khuôn mặt không tương thích với phiên bản đang dùng.";
            case FACE_NOT_MATCHED -> "Khuôn mặt không khớp với mẫu đã đăng ký.";
            case SERVICE_UNAVAILABLE -> "Dịch vụ tạm thời chưa sẵn sàng.";
        };
        return ResponseEntity.status(status).body(ApiEnvelope.fail(failure.code().name(), message,
                status.is5xxServerError(), Map.of(), "live"));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            ServletRequestBindingException.class})
    ResponseEntity<ApiEnvelope<Void>> invalidRequest() {
        return biometricFailure(new BiometricFailure(BiometricFailure.Code.INVALID_REQUEST));
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class, IllegalStateException.class})
    ResponseEntity<ApiEnvelope<Void>> unavailable() {
        ApiEnvelope<Void> result = ApiEnvelope.fail("TRANSIENT_ERROR", "Dịch vụ tạm thời chưa sẵn sàng.",
                true, Map.of(), "live");
        LOG.atError().addKeyValue("requestId", result.meta().get("requestId")).log("M3 operation failed");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(result);
    }
}
