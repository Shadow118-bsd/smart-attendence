package com.smartattendance.mobile.core.network;

import java.util.Map;

public class ApiEnvelope<T> {
    public boolean success;
    public T data;
    public ApiError error;
    public Map<String, Object> meta;

    public static class ApiError {
        public String code;
        public String message;
        public boolean retryable;
        public Map<String, Object> details;
    }
}
