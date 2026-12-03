package com.paykaro.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Order {
    public final String id;
    public final String clientId;
    public final BigDecimal amount;
    public final String payee;
    public final String description;
    public final Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    public boolean paid;

    public Order(String id, String clientId, BigDecimal amount, String payee, String description) {
        this.id = id;
        this.clientId = clientId;
        this.amount = amount;
        this.payee = payee;
        this.description = description;
    }

    public Map<String, Object> toMap() {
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
