package com.paykaro;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One payment attempt. Statuses: requires_otp, requires_bank_auth, pending (UPI),
 * then a final success or failed. Card numbers are never stored, only network, type and last 4.
 */
final class Payment {
    static final long UPI_COLLECT_TTL_MS = 20_000;
    static final long UPI_QR_TTL_MS = 300_000;

    final String id;
    final Order order;
    final String method;
    final String phone;
    final String email;
    final Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);

    String status = "created";
    String methodLabel;
    String errorCode;
    String errorReason;

    String cardNetwork;
    String cardType;
    String cardLast4;
    String vpa;
    String upiFlow;
    String bankName;

    // Internal state, never serialized
    String cardOutcome;
    String upiBehavior;
    int otpAttempts;
    boolean bankAuthenticated;
    long startedAtMs;

    Payment(String id, Order order, String method, String phone, String email) {
        this.id = id;
        this.order = order;
        this.method = method;
        this.phone = phone;
        this.email = email;
    }

    boolean isFinal() {
        return "success".equals(status) || "failed".equals(status);
    }

    BigDecimal amount() {
        return order.amount;
    }

    Map<String, Object> toMap(long nowMs) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("order_id", order.id);
        m.put("amount", order.amount);
        m.put("currency", "INR");
        m.put("payee", order.payee);
        m.put("description", order.description);
        m.put("status", status);
        m.put("method", method);
        m.put("method_label", methodLabel);
        m.put("error_code", errorCode);
        m.put("error_reason", errorReason);
        Map<String, Object> contact = new LinkedHashMap<>();
        contact.put("phone", "+91" + phone);
        contact.put("email", email);
        m.put("contact", contact);
        m.put("created_at", createdAt.toString());
        if (cardLast4 != null) {
            Map<String, Object> card = new LinkedHashMap<>();
            card.put("network", cardNetwork);
            card.put("type", cardType);
            card.put("last4", cardLast4);
            m.put("card", card);
        }
        if (upiFlow != null) {
            Map<String, Object> upi = new LinkedHashMap<>();
            if (vpa != null) upi.put("vpa", vpa);
            upi.put("flow", upiFlow);
            m.put("upi", upi);
        }
        if (bankName != null) {
            Map<String, Object> nb = new LinkedHashMap<>();
            nb.put("bank", bankName);
            m.put("netbanking", nb);
        }
        if ("requires_otp".equals(status)) m.put("attempts_left", 3 - otpAttempts);
        if ("requires_bank_auth".equals(status)) m.put("bank_authenticated", bankAuthenticated);
        if ("pending".equals(status) && "collect".equals(upiFlow)) {
            m.put("expires_in", Math.max(0, (UPI_COLLECT_TTL_MS - (nowMs - startedAtMs) + 999) / 1000));
        }
        return m;
    }
}
