package com.smartattendance.modules.biometrics.contracts;

public final class BiometricFailure extends RuntimeException {
    public enum Code {
        AUTHENTICATION_REQUIRED, INVALID_REQUEST, DEVICE_MISMATCH, FORBIDDEN, FACE_ALREADY_ENROLLED,
        IDEMPOTENCY_CONFLICT, CAPTURE_ALREADY_USED, INVALID_FACE_EVIDENCE, FACE_PROFILE_REQUIRED,
        FACE_MODEL_MISMATCH, FACE_NOT_MATCHED, SERVICE_UNAVAILABLE
    }

    private final Code code;

    public BiometricFailure(Code code) {
        super(code.name());
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
