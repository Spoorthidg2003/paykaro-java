package com.paykaro;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Route table: maps HTTP method + path to PaymentService calls. */
final class Api {
    record Result(int status, Object body) {}

    private static final Pattern CLIENT_ID = Pattern.compile("^[A-Za-z0-9_-]{8,64}$");
    private static final Pattern PAYMENT =
            Pattern.compile("^/api/payments/([A-Za-z0-9_]{1,40})(?:/(otp|simulate|cancel|bank/login|bank/decision))?$");

    private final PaymentService svc;

    Api(LongSupplier clock) {
        this.svc = new PaymentService(clock);
    }

    Result route(String method, String path, String clientIdHeader, Supplier<Map<String, Object>> body) {
        if (path.equals("/api/health")) {
            allow(method, "GET");
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("status", "ok");
            m.put("time", Instant.now().toString());
            return new Result(200, m);
        }
        if (path.equals("/api/test-data")) {
            allow(method, "GET");
            return new Result(200, TestData.describe());
        }
        if (path.equals("/api/orders")) {
            allow(method, "POST");
            return new Result(201, svc.createOrder(client(clientIdHeader), body.get()));
        }
        if (path.equals("/api/payments")) {
            if (method.equals("GET")) return new Result(200, svc.history(client(clientIdHeader)));
            allow(method, "DELETE");
            return new Result(200, Map.of("cleared", svc.clearHistory(client(clientIdHeader))));
        }
        switch (path) {
            case "/api/payments/card" -> { allow(method, "POST"); return new Result(201, svc.createCard(client(clientIdHeader), body.get())); }
            case "/api/payments/upi" -> { allow(method, "POST"); return new Result(201, svc.createUpi(client(clientIdHeader), body.get())); }
            case "/api/payments/upi-qr" -> { allow(method, "POST"); return new Result(201, svc.createUpiQr(client(clientIdHeader), body.get())); }
            case "/api/payments/netbanking" -> { allow(method, "POST"); return new Result(201, svc.createNetbanking(client(clientIdHeader), body.get())); }
            default -> { }
        }
        Matcher m = PAYMENT.matcher(path);
        if (m.matches()) {
            String id = m.group(1);
            String action = m.group(2);
            if (action == null) {
                allow(method, "GET");
                return new Result(200, svc.get(client(clientIdHeader), id));
            }
            allow(method, "POST");
            String c = client(clientIdHeader);
            return new Result(200, switch (action) {
                case "otp" -> svc.verifyOtp(c, id, body.get());
                case "simulate" -> svc.simulateQr(c, id, body.get());
                case "cancel" -> svc.cancel(c, id);
                case "bank/login" -> svc.bankLogin(c, id, body.get());
                default -> svc.bankDecision(c, id, body.get());
            });
        }
        throw ApiException.notFound("NOT_FOUND", "No such endpoint.");
    }

    private static void allow(String actual, String expected) {
        if (!expected.equals(actual)) {
            throw new ApiException(405, "METHOD_NOT_ALLOWED", "Use " + expected + " for this endpoint.");
        }
    }

    private static String client(String header) {
        if (header == null || !CLIENT_ID.matcher(header).matches()) {
            throw new ApiException(400, "MISSING_CLIENT_ID",
                    "Send an X-Client-Id header of 8 to 64 letters, digits, dashes or underscores.");
        }
        return header;
    }
}
