package com.smartattendance.modules.payroll.internal.presentation;

import com.smartattendance.modules.payroll.internal.application.Ledger;
import com.smartattendance.shared.ApiEnvelope;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes=PayrollController.class)
public class PayrollErrors {
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiEnvelope<Void>> error(Exception ex) {
        int status=503;
        String code="TRANSIENT_ERROR";
        if (ex instanceof IllegalArgumentException || ex instanceof org.springframework.http.converter.HttpMessageNotReadableException
                || ex instanceof org.springframework.web.method.annotation.MethodArgumentTypeMismatchException) {
            status=400; code="INVALID_REQUEST";
        } else if (ex instanceof org.springframework.security.core.AuthenticationException) {
            status=401; code="UNAUTHORIZED";
        } else if (ex instanceof SecurityException || ex instanceof org.springframework.security.access.AccessDeniedException) {
            status=403; code="FORBIDDEN";
        } else if (ex instanceof Ledger.Changed || ex instanceof org.springframework.dao.DuplicateKeyException) {
            status=409; code="PAYROLL_CONFLICT";
        } else if (ex instanceof Ledger.Blocked) {
            status=422; code="PAYROLL_BLOCKED";
        }
        return ResponseEntity.status(status).body(ApiEnvelope.fail(code,"Không thể xử lý yêu cầu bảng lương.",
                status==503,null,"LIVE"));
    }
}
