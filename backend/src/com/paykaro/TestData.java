package com.paykaro;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The only credentials PayKaro accepts. Everything else is rejected. */
final class TestData {
    private TestData() {}

    static final String OTP = "123456";
    static final String BANK_USER = "testuser";
    static final String BANK_PASSWORD = "test123";

    record Card(String type, String outcome) {}

    record Outcome(String status, String code, String reason) {}

    record Bank(String id, String name) {}

    static final Map<String, Card> CARDS = new LinkedHashMap<>();
    static final Map<String, Outcome> OUTCOMES = new LinkedHashMap<>();
    /** UPI ID -> how a collect request behaves. */
    static final Map<String, String> VPAS = new LinkedHashMap<>();
    static final List<Bank> BANKS = List.of(
            new Bank("northwind", "Northwind Bank"),
            new Bank("meridian", "Meridian Co-op Bank"),
            new Bank("harbor", "Harbor National"),
            new Bank("saffron", "Saffron Bank"));

    static {
        CARDS.put("4111111111111111", new Card("Credit", "success"));
        CARDS.put("5555555555554444", new Card("Credit", "success"));
        CARDS.put("378282246310005", new Card("Credit", "success"));
        CARDS.put("6080000000000026", new Card("Credit", "success"));
        CARDS.put("4000056655665556", new Card("Debit", "success"));
        CARDS.put("5200828282828210", new Card("Debit", "success"));
        CARDS.put("6522000000000014", new Card("Debit", "success"));
        CARDS.put("4000000000000002", new Card("Credit", "declined"));
        CARDS.put("4000000000009995", new Card("Debit", "insufficient_funds"));
        CARDS.put("4000000000000069", new Card("Credit", "expired_card"));
        CARDS.put("4000000000000127", new Card("Credit", "incorrect_cvv"));

        OUTCOMES.put("success", new Outcome("success", null, null));
        OUTCOMES.put("declined", new Outcome("failed", "CARD_DECLINED", "The issuing bank declined this card."));
        OUTCOMES.put("insufficient_funds", new Outcome("failed", "INSUFFICIENT_FUNDS", "The account doesn’t have enough balance."));
        OUTCOMES.put("expired_card", new Outcome("failed", "EXPIRED_CARD", "The bank reports this card has expired."));
        OUTCOMES.put("incorrect_cvv", new Outcome("failed", "INCORRECT_CVV", "The CVV doesn’t match the card."));
        OUTCOMES.put("otp_failed", new Outcome("failed", "AUTHENTICATION_FAILED", "Too many incorrect OTP attempts."));
        OUTCOMES.put("cancelled", new Outcome("failed", "PAYMENT_CANCELLED", "The payment was cancelled before it completed."));
        OUTCOMES.put("upi_declined", new Outcome("failed", "UPI_DECLINED", "The request was declined in the UPI app."));
        OUTCOMES.put("upi_expired", new Outcome("failed", "UPI_REQUEST_EXPIRED", "The request wasn’t approved in time."));
        OUTCOMES.put("nb_rejected", new Outcome("failed", "BANK_REJECTED", "The payment was rejected on the bank page."));

        VPAS.put("success@paykaro", "success");
        VPAS.put("failure@paykaro", "failure");
        VPAS.put("pending@paykaro", "pending");
        VPAS.put("timeout@paykaro", "timeout");
    }

    static Bank bank(String id) {
        for (Bank b : BANKS) if (b.id().equals(id)) return b;
        return null;
    }

    /** Public description of the test credentials (served at /api/test-data). */
    static Map<String, Object> describe() {
        List<Object> cards = new ArrayList<>();
        CARDS.forEach((number, c) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("number", number);
            m.put("network", Validators.network(number));
            m.put("type", c.type());
            m.put("outcome", c.outcome());
            cards.add(m);
        });
        List<Object> vpas = new ArrayList<>();
        VPAS.forEach((vpa, behavior) -> vpas.add(Map.of("vpa", vpa, "behavior", behavior)));
        List<Object> banks = new ArrayList<>();
        for (Bank b : BANKS) banks.add(Map.of("id", b.id(), "name", b.name()));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("cards", cards);
        out.put("card_otp", OTP);
        out.put("upi_ids", vpas);
        out.put("banks", banks);
        out.put("bank_user", BANK_USER);
        out.put("bank_password", BANK_PASSWORD);
        return out;
    }
}
