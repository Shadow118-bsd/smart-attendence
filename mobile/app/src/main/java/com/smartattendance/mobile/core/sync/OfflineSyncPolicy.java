package com.smartattendance.mobile.core.sync;

/**
 * Pure-Java Offline Sync Policy (BR-005 / EC-06):
 * - Chỉ retry HTTP tạm thời: 408, 429, >= 500
 * - Chuyển FAILED (Dead-Letter) sau MAX_RETRIES = 5 hoặc gặp lỗi 4xx nghiệp vụ
 * - FIFO Ordering Barrier: dừng batch nếu CHECK_IN đang PENDING để không gửi HEARTBEAT/CHECK_OUT trước CHECK_IN
 */
public class OfflineSyncPolicy {
    public static final int MAX_RETRIES = 5;

    public static boolean isRetryableHttpCode(int httpCode) {
        return httpCode == 408 || httpCode == 429 || httpCode >= 500;
    }

    public static String resolveNextStatus(boolean isSuccessful, int httpCode, int nextRetryCount) {
        if (isSuccessful) {
            return "SYNCED";
        }
        if (isRetryableHttpCode(httpCode) && nextRetryCount < MAX_RETRIES) {
            return "PENDING";
        }
        return "FAILED";
    }

    // Implements: BR-005 / 2.25 — separate immediate 4xx rejections from dead-letter sync failures.
    public static String resolveNextStatus(
            boolean isSuccessful, int httpCode, int nextRetryCount, String errorCode) {
        String base = resolveNextStatus(isSuccessful, httpCode, nextRetryCount);
        if (!"FAILED".equals(base)) {
            return base;
        }
        if (httpCode == 400
                || httpCode == 409
                || (httpCode == 422 && FACE_MISMATCH.equals(errorCode))) {
            return "REJECTED";
        }
        return "FAILED";
    }

    public static final String FACE_MISMATCH = "FACE_NOT_MATCHED";

    static String rejectionReason(int status, String code, String message, String fallback) {
        if (status == 422 && FACE_MISMATCH.equals(code)) return FACE_MISMATCH;
        return message == null || FACE_MISMATCH.equals(message) ? fallback : message;
    }

    public static boolean shouldStopBatchAfterFailure(String eventType, String nextStatus) {
        return "CHECK_IN".equals(eventType) && "PENDING".equals(nextStatus);
    }
}
