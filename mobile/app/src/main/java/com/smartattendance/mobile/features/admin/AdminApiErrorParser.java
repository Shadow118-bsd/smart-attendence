package com.smartattendance.mobile.features.admin;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import okhttp3.ResponseBody;
import retrofit2.Response;

/**
 * Chuyển đổi phản hồi lỗi API sang thông báo tiếng Việt thân thiện, tuân thủ REQ-UX-COPY.
 */
public final class AdminApiErrorParser {

    private static final Gson GSON = new Gson();

    private AdminApiErrorParser() {}

    public static final class ParsedError {
        public final String code;
        public final String message;

        public ParsedError(String code, String message) {
            this.code = code;
            this.message = message;
        }
    }

    public static ParsedError parse(Response<?> response, String fallbackCode, String fallbackMessage) {
        if (response == null) return new ParsedError(fallbackCode, fallbackMessage);
        String rawBody = readErrorBody(response.errorBody());
        String parsedCode = extractCodeFromJson(rawBody);
        String parsedMsg = extractFromJson(rawBody);
        String resolvedCode = (parsedCode != null && !parsedCode.isBlank()) ? parsedCode : fallbackCode;
        if (parsedMsg != null && !parsedMsg.isBlank()) {
            return new ParsedError(resolvedCode, sanitize(parsedMsg));
        }
        return new ParsedError(resolvedCode, fallbackMessageForHttpCode(response.code(), fallbackMessage));
    }

    public static String extractMessage(Response<?> response, String fallback) {
        if (response == null) return fallback;
        String parsed = extractFromJson(readErrorBody(response.errorBody()));
        if (parsed != null && !parsed.isBlank()) {
            return sanitize(parsed);
        }
        return fallbackMessageForHttpCode(response.code(), fallback);
    }

    private static String fallbackMessageForHttpCode(int code, String fallback) {
        if (code == 401) return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.";
        if (code == 403) return "Tài khoản hiện tại không có quyền thực hiện thao tác này.";
        if (code == 404) return "Không tìm thấy dữ liệu yêu cầu.";
        if (code == 409) return "Dữ liệu bị trùng lặp hoặc xung đột lịch làm việc. Vui lòng kiểm tra lại.";
        if (code == 422) return "Chưa đủ điều kiện nghiệp vụ để thực hiện thao tác này.";
        if (code == 503) return "Dịch vụ đang tạm thời bận. Vui lòng thử lại sau.";
        return fallback;
    }

    public static String extractCodeFromJson(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) return null;
        try {
            JsonObject root = GSON.fromJson(rawBody, JsonObject.class);
            if (root != null && root.has("error") && root.get("error").isJsonObject()) {
                JsonObject err = root.getAsJsonObject("error");
                if (err.has("code") && !err.get("code").isJsonNull()) {
                    return err.get("code").getAsString();
                }
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    public static String extractFromJson(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) return null;
        try {
            JsonObject root = GSON.fromJson(rawBody, JsonObject.class);
            if (root != null && root.has("error") && root.get("error").isJsonObject()) {
                JsonObject err = root.getAsJsonObject("error");
                if (err.has("message") && !err.get("message").isJsonNull()) {
                    return err.get("message").getAsString();
                }
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    private static String readErrorBody(ResponseBody body) {
        if (body == null) return null;
        try {
            return body.string();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String sanitize(String msg) {
        if (msg.toUpperCase().contains("JWT")) {
            return "Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.";
        }
        return msg;
    }
}
