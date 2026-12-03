package com.paykaro.controller;

import com.paykaro.TestData;
import com.paykaro.service.PaymentService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
class PaymentController {

    private final PaymentService svc;

    PaymentController(PaymentService svc) {
        this.svc = svc;
    }

    @GetMapping("/health")
    Map<String, Object> health() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "ok");
        m.put("time", Instant.now().toString());
        return m;
    }

    @GetMapping("/test-data")
    Map<String, Object> testData() {
        return TestData.describe();
    }

    @PostMapping("/payments/card")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> createCard(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId,
            @RequestBody(required = false) Map<String, Object> body) {
        return svc.createCard(ClientIds.require(clientId), body != null ? body : Map.of());
    }

    @PostMapping("/payments/upi")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> createUpi(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId,
            @RequestBody(required = false) Map<String, Object> body) {
        return svc.createUpi(ClientIds.require(clientId), body != null ? body : Map.of());
    }

    @PostMapping("/payments/upi-qr")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> createUpiQr(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId,
            @RequestBody(required = false) Map<String, Object> body) {
        return svc.createUpiQr(ClientIds.require(clientId), body != null ? body : Map.of());
    }

    @PostMapping("/payments/netbanking")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> createNetbanking(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId,
            @RequestBody(required = false) Map<String, Object> body) {
        return svc.createNetbanking(ClientIds.require(clientId), body != null ? body : Map.of());
    }

    @GetMapping("/payments")
    List<Object> history(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId) {
        return svc.history(ClientIds.require(clientId));
    }

    @DeleteMapping("/payments")
    Map<String, Object> clearHistory(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId) {
        return Map.of("cleared", svc.clearHistory(ClientIds.require(clientId)));
    }

    @GetMapping("/payments/{id}")
    Map<String, Object> getPayment(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId,
            @PathVariable String id) {
        return svc.get(ClientIds.require(clientId), id);
    }

    @PostMapping("/payments/{id}/otp")
    Map<String, Object> verifyOtp(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId,
            @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body) {
        return svc.verifyOtp(ClientIds.require(clientId), id, body != null ? body : Map.of());
    }

    @PostMapping("/payments/{id}/simulate")
    Map<String, Object> simulate(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId,
            @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body) {
        return svc.simulateQr(ClientIds.require(clientId), id, body != null ? body : Map.of());
    }

    @PostMapping("/payments/{id}/cancel")
    Map<String, Object> cancel(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId,
            @PathVariable String id) {
        return svc.cancel(ClientIds.require(clientId), id);
    }

    @PostMapping("/payments/{id}/bank/login")
    Map<String, Object> bankLogin(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId,
            @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body) {
        return svc.bankLogin(ClientIds.require(clientId), id, body != null ? body : Map.of());
    }

    @PostMapping("/payments/{id}/bank/decision")
    Map<String, Object> bankDecision(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId,
            @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body) {
        return svc.bankDecision(ClientIds.require(clientId), id, body != null ? body : Map.of());
    }

    @RequestMapping("/payments/**")
    Map<String, Object> paymentsNotFound() {
        throw com.paykaro.exception.ApiException.notFound("NOT_FOUND", "No such endpoint.");
    }
}
