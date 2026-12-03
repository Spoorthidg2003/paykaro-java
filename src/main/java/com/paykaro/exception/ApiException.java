package com.paykaro.exception;

import java.util.LinkedHashMap;
import java.util.Map;

@SuppressWarnings("serial")
public final class ApiException extends RuntimeException {
    public final int status;
    public final String code;
    public final transient Map<String, Object> extra;

    public ApiException(int status, String code, String message) {
        this(status, code, message, Map.of());
    }

    public ApiException(int status, String code, String message, Map<String, Object> extra) {
        super(message, null, false, false);
        this.status = status;
        this.code = code;
        this.extra = extra;
    }

    public static ApiException validation(Map<String, String> fields) {
        return new ApiException(400, "VALIDATION_ERROR", "Some details are invalid.", Map.of("fields", fields));
    }

    public static ApiException notFound(String code, String message) {
        return new ApiException(404, code, message);
    }

    public static ApiException conflict(String code, String message) {
        return new ApiException(409, code, message);
    }

    public Map<String, Object> body() {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("code", code);
        e.put("message", getMessage());
        e.putAll(extra);
        return Map.of("error", e);
    }
}
