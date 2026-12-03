package com.paykaro;

import java.util.LinkedHashMap;
import java.util.Map;

/** An error that maps directly to an HTTP status and a JSON error body. */
@SuppressWarnings("serial") // never serialized
final class ApiException extends RuntimeException {
    final int status;
    final String code;
    final transient Map<String, Object> extra;

    ApiException(int status, String code, String message) {
        this(status, code, message, Map.of());
    }

    ApiException(int status, String code, String message, Map<String, Object> extra) {
        super(message, null, false, false); // no stack trace: these are expected outcomes
        this.status = status;
        this.code = code;
        this.extra = extra;
    }

    static ApiException validation(Map<String, String> fields) {
        return new ApiException(400, "VALIDATION_ERROR", "Some details are invalid.", Map.of("fields", fields));
    }

    static ApiException notFound(String code, String message) {
        return new ApiException(404, code, message);
    }

    static ApiException conflict(String code, String message) {
        return new ApiException(409, code, message);
    }

    Map<String, Object> body() {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("code", code);
        e.put("message", getMessage());
        e.putAll(extra);
        return Map.of("error", e);
    }
}
