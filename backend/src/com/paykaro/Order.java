package com.paykaro;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/** What the merchant is asking to be paid. Payments are attempts against an order. */
final class Order {
    final String id;
    final String clientId;
    final BigDecimal amount;
    final String payee;
    final String description;
    final Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    boolean paid;

    Order(String id, String clientId, BigDecimal amount, String payee, String description) {
        this.id = id;
        this.clientId = clientId;
        this.amount = amount;
        this.payee = payee;
        this.description = description;
    }

    Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("amount", amount);
        m.put("currency", "INR");
        m.put("payee", payee);
        m.put("description", description);
        m.put("status", paid ? "paid" : "created");
        m.put("created_at", createdAt.toString());
        return m;
    }
}
