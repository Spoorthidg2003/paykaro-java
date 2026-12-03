package com.paykaro.controller;

import com.paykaro.service.PaymentService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/orders")
class OrderController {

    private final PaymentService svc;

    OrderController(PaymentService svc) {
        this.svc = svc;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> create(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId,
            @RequestBody(required = false) Map<String, Object> body) {
        return svc.createOrder(ClientIds.require(clientId), body != null ? body : Map.of());
    }

    @GetMapping("/{id}")
    Map<String, Object> get(
            @RequestHeader(value = "X-Client-Id", required = false) String clientId,
            @PathVariable String id) {
        return svc.getOrder(ClientIds.require(clientId), id);
    }
}
