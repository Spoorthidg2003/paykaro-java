package com.paykaro.exception;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

@RestControllerAdvice
class GlobalExceptionHandler {

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, Object>> handle(ApiException e) {
        return ResponseEntity.status(e.status).body(e.body());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> handleBadJson(HttpMessageNotReadableException e) {
        return error(400, "BAD_REQUEST",
                "The request body must be a valid JSON object. (" + e.getMostSpecificCause().getMessage() + ")");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<Map<String, Object>> handleMethodNotAllowed(HttpRequestMethodNotSupportedException e) {
        String[] methods = e.getSupportedMethods();
        String allowed = methods == null ? "" : Arrays.stream(methods).collect(Collectors.joining(", "));
        return ResponseEntity.status(405)
                .header("Allow", allowed)
                .body(new ApiException(405, "METHOD_NOT_ALLOWED",
                        "Use " + allowed + " for this endpoint.").body());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<Map<String, Object>> handleNotFound() {
        return error(404, "NOT_FOUND", "No such endpoint.");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, Object>> handleGeneric(Exception e) {
        e.printStackTrace();
        return error(500, "INTERNAL_ERROR", "Something went wrong on the server.");
    }

    private static ResponseEntity<Map<String, Object>> error(int status, String code, String message) {
        return ResponseEntity.status(status).body(new ApiException(status, code, message).body());
    }
}
