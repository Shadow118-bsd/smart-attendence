package com.smartattendance.modules.attendance.internal.presentation;

import com.smartattendance.modules.attendance.internal.domain.AttendanceFailure;
import com.smartattendance.shared.ApiEnvelope;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice(basePackageClasses = AttendanceController.class)
class AttendanceErrors {
    @ExceptionHandler(AttendanceFailure.class)
    ResponseEntity<ApiEnvelope<Void>> handle(AttendanceFailure failure) {
        HttpStatus status = switch (failure.code()) {
            case INVALID_REQUEST -> HttpStatus.BAD_REQUEST;
            case SHIFT_NOT_ASSIGNED, BRANCH_MISMATCH -> HttpStatus.FORBIDDEN;
            case SESSION_NOT_FOUND, CORRECTION_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case SESSION_ALREADY_CLOSED, SESSION_ALREADY_OPEN, INVALID_SESSION_TRANSITION, IDEMPOTENCY_CONFLICT,
                    CORRECTION_VERSION_CONFLICT ->
                    HttpStatus.CONFLICT;
            default -> HttpStatus.UNPROCESSABLE_ENTITY;
        };
        String message = switch (failure.code()) {
            case SHIFT_NOT_ASSIGNED -> "Bạn chưa được xếp ca này.";
            case BRANCH_MISMATCH -> "Vui lòng dùng đúng chi nhánh của ca.";
            case OUTSIDE_GEOFENCE -> "Bạn đang ở ngoài khu vực chấm công của ca.";
            case UNAPPROVED_WIFI_BSSID -> "Vui lòng kết nối Wi-Fi đã đăng ký của chi nhánh.";
            case MOCK_LOCATION_REJECTED -> "Vị trí trên thiết bị chưa hợp lệ.";
            case SESSION_NOT_FOUND -> "Chưa tìm thấy phiên chấm công của bạn.";
            case SESSION_ALREADY_CLOSED -> "Ca này đã kết thúc.";
            case SESSION_ALREADY_OPEN -> "Bạn đã có phiên chấm công.";
            case OFFLINE_SYNC_EXPIRED -> "Đã quá hạn đồng bộ chấm công. Vui lòng gửi giải trình cho ca.";
            case CLOCK_SKEW_EXCEEDED -> "Vui lòng bật ngày giờ tự động trên điện thoại.";
            case CHECK_IN_TOO_EARLY -> "Bạn chỉ có thể vào ca sớm tối đa 15 phút.";
            case EVENT_OUT_OF_ORDER -> "Thời gian chấm công không đúng thứ tự.";
            case INVALID_SESSION_TRANSITION -> "Trạng thái ca hiện tại chưa cho phép thao tác này.";
            case INVALID_REQUEST -> "Yêu cầu chấm công chưa đầy đủ hoặc sai định dạng.";
            case IDEMPOTENCY_CONFLICT -> "Mã yêu cầu đã được dùng cho một thao tác khác.";
            case CORRECTION_EVIDENCE_REQUIRED -> "Vui lòng bổ sung ảnh bằng chứng cho đơn giải trình.";
            case CORRECTION_NOT_FOUND -> "Chưa tìm thấy đơn giải trình.";
            case CORRECTION_VERSION_CONFLICT -> "Đơn giải trình đã thay đổi. Vui lòng tải lại.";
            case TEMP_OUT_LIMIT_EXCEEDED -> "Bạn đã dùng hết số lần ra ngoài tạm thời cho phép trong ca này.";
        };
        return ResponseEntity.status(status).body(ApiEnvelope.fail(failure.code().name(), message, false, Map.of(), "live"));
    }
}
