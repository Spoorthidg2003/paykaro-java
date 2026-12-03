package com.paykaro;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * The gateway's brain: validates requests and runs each payment through its state machine.
 * State is in memory only (bounded), so it resets on restart. Every public method is
 * synchronized, which is plenty for a practice gateway.
 */
final class PaymentService {
    private static final int MAX_ORDERS = 2000;
    private static final int MAX_PAYMENTS = 4000;
    private static final int HISTORY_LIMIT = 50;
    private static final BigDecimal MIN_AMOUNT = BigDecimal.ONE;
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("500000");
    private static final Pattern VPA = Pattern.compile("^[a-z0-9._-]{2,}@[a-z]{2,}$");
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final LongSupplier clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Order> orders = bounded(MAX_ORDERS);
    private final Map<String, Payment> payments = bounded(MAX_PAYMENTS);

    PaymentService(LongSupplier clock) {
        this.clock = clock;
    }

    private static <V> Map<String, V> bounded(int max) {
        return new LinkedHashMap<>() {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > max;
            }
        };
    }

    // ---------- Orders ----------

    synchronized Map<String, Object> createOrder(String clientId, Map<String, Object> body) {
        Map<String, String> f = new LinkedHashMap<>();
        BigDecimal amount = parseAmount(body.get("amount"), f);
        String payee = str(body, "payee");
        String description = str(body, "description");
        if (payee.isEmpty()) f.put("payee", "Enter the payee company name.");
        else if (payee.length() > 40) f.put("payee", "Use at most 40 characters.");
        if (description.isEmpty()) description = "Payment";
        if (description.length() > 50) f.put("description", "Use at most 50 characters.");
        if (!f.isEmpty()) throw ApiException.validation(f);
        Order o = new Order("order_" + token(12), clientId, amount, payee, description);
        orders.put(o.id, o);
        return o.toMap();
    }

    // ---------- Creating payments ----------

    synchronized Map<String, Object> createCard(String clientId, Map<String, Object> b) {
        Order order = openOrder(clientId, b);
        Map<String, String> f = new LinkedHashMap<>();
        String number = Validators.digits(str(b, "number"));
        String network = Validators.network(number);
        putIfError(f, "number", Validators.cardNumberError(number));
        putIfError(f, "expiry", Validators.expiryError(str(b, "expiry")));
        putIfError(f, "cvv", Validators.cvvError(str(b, "cvv"), network));
        String name = str(b, "name");
        putIfError(f, "name", Validators.nameError(name));
        String[] contact = contact(b, f);
        if (!f.isEmpty()) throw ApiException.validation(f);

        TestData.Card card = TestData.CARDS.get(number);
        Payment p = newPayment(order, "card", contact);
        p.cardNetwork = network;
        p.cardType = card.type();
        p.cardLast4 = number.substring(number.length() - 4);
        p.cardOutcome = card.outcome();
        p.methodLabel = network + " " + card.type().toLowerCase(Locale.ROOT) + " •••• " + p.cardLast4;
        p.status = "requires_otp";
        return view(p);
    }

    synchronized Map<String, Object> createUpi(String clientId, Map<String, Object> b) {
        Order order = openOrder(clientId, b);
        Map<String, String> f = new LinkedHashMap<>();
        String vpa = str(b, "vpa").toLowerCase(Locale.ROOT);
        if (vpa.isEmpty()) f.put("vpa", "Enter a UPI ID, like success@paykaro.");
        else if (!VPA.matcher(vpa).matches()) f.put("vpa", "That isn’t a valid UPI ID. It looks like name@bank.");
        else if (!TestData.VPAS.containsKey(vpa))
            f.put("vpa", "This UPI ID isn’t registered in test mode. Find one under the Test data tab.");
        String[] contact = contact(b, f);
        if (!f.isEmpty()) throw ApiException.validation(f);

        Payment p = newPayment(order, "upi", contact);
        p.vpa = vpa;
        p.upiFlow = "collect";
        p.upiBehavior = TestData.VPAS.get(vpa);
        p.methodLabel = "UPI " + vpa;
        p.status = "pending";
        p.startedAtMs = clock.getAsLong();
        return view(p);
    }

    synchronized Map<String, Object> createUpiQr(String clientId, Map<String, Object> b) {
        Order order = openOrder(clientId, b);
        Map<String, String> f = new LinkedHashMap<>();
        String[] contact = contact(b, f);
        if (!f.isEmpty()) throw ApiException.validation(f);
        Payment p = newPayment(order, "upi", contact);
        p.upiFlow = "qr";
        p.methodLabel = "UPI QR";
        p.status = "pending";
        p.startedAtMs = clock.getAsLong();
        return view(p);
    }

    synchronized Map<String, Object> createNetbanking(String clientId, Map<String, Object> b) {
        Order order = openOrder(clientId, b);
        Map<String, String> f = new LinkedHashMap<>();
        TestData.Bank bank = TestData.bank(str(b, "bank_id"));
        if (bank == null) f.put("bank_id", "Choose a bank to continue.");
        String[] contact = contact(b, f);
        if (!f.isEmpty()) throw ApiException.validation(f);
        Payment p = newPayment(order, "netbanking", contact);
        p.bankName = bank.name();
        p.methodLabel = "Net banking, " + bank.name();
        p.status = "requires_bank_auth";
        return view(p);
    }

    // ---------- Driving a payment forward ----------

    synchronized Map<String, Object> verifyOtp(String clientId, String id, Map<String, Object> b) {
        Payment p = owned(clientId, id);
        refresh(p);
        requireStatus(p, "requires_otp", "This payment isn’t waiting for an OTP.");
        String otp = str(b, "otp");
        if (otp.length() != 6 || !otp.matches("\\d{6}")) {
            throw ApiException.validation(Map.of("otp", "Enter all 6 digits."));
        }
        if (!TestData.OTP.equals(otp)) {
            p.otpAttempts++;
            if (p.otpAttempts >= 3) {
                settle(p, "otp_failed");
                return view(p);
            }
            int left = 3 - p.otpAttempts;
            throw new ApiException(400, "INCORRECT_OTP",
                    "Incorrect OTP. " + left + (left == 1 ? " attempt" : " attempts") + " left.",
                    Map.of("attempts_left", left));
        }
        settle(p, p.cardOutcome);
        return view(p);
    }

    synchronized Map<String, Object> simulateQr(String clientId, String id, Map<String, Object> b) {
        Payment p = owned(clientId, id);
        refresh(p);
        if (!"qr".equals(p.upiFlow)) throw ApiException.conflict("INVALID_STATE", "Only QR payments can be simulated.");
        requireStatus(p, "pending", "This payment has already completed.");
        String result = str(b, "result");
        switch (result) {
            case "success" -> settle(p, "success");
            case "failure" -> settle(p, "upi_declined");
            default -> throw ApiException.validation(Map.of("result", "Use \"success\" or \"failure\"."));
        }
        return view(p);
    }

    synchronized Map<String, Object> bankLogin(String clientId, String id, Map<String, Object> b) {
        Payment p = owned(clientId, id);
        requireStatus(p, "requires_bank_auth", "This payment isn’t waiting for a bank sign-in.");
        if (!TestData.BANK_USER.equals(str(b, "user")) || !TestData.BANK_PASSWORD.equals(rawStr(b, "password"))) {
            throw new ApiException(401, "INVALID_BANK_CREDENTIALS", "Incorrect customer ID or password.");
        }
        p.bankAuthenticated = true;
        return view(p);
    }

    synchronized Map<String, Object> bankDecision(String clientId, String id, Map<String, Object> b) {
        Payment p = owned(clientId, id);
        requireStatus(p, "requires_bank_auth", "This payment isn’t waiting for a bank decision.");
        if (!p.bankAuthenticated) throw ApiException.conflict("INVALID_STATE", "Sign in to the bank first.");
        if (!(b.get("authorize") instanceof Boolean authorize)) {
            throw ApiException.validation(Map.of("authorize", "Send true or false."));
        }
        settle(p, authorize ? "success" : "nb_rejected");
        return view(p);
    }

    synchronized Map<String, Object> cancel(String clientId, String id) {
        Payment p = owned(clientId, id);
        refresh(p);
        if (p.isFinal()) throw ApiException.conflict("INVALID_STATE", "This payment has already completed.");
        settle(p, "cancelled");
        return view(p);
    }

    // ---------- Reading ----------

    synchronized Map<String, Object> get(String clientId, String id) {
        Payment p = owned(clientId, id);
        refresh(p);
        return view(p);
    }

    /** Completed payments only, newest first. Abandoned in-flight attempts are not listed. */
    synchronized List<Object> history(String clientId) {
        List<Payment> mine = new ArrayList<>();
        for (Payment p : payments.values()) {
            if (!p.order.clientId.equals(clientId)) continue;
            refresh(p);
            if (p.isFinal()) mine.add(p);
        }
        mine.sort(Comparator.comparing((Payment p) -> p.createdAt).reversed());
        List<Object> out = new ArrayList<>();
        long now = clock.getAsLong();
        for (Payment p : mine.subList(0, Math.min(HISTORY_LIMIT, mine.size()))) out.add(p.toMap(now));
        return out;
    }

    synchronized int clearHistory(String clientId) {
        int before = payments.size();
        payments.values().removeIf(p -> {
            if (!p.order.clientId.equals(clientId)) return false;
            refresh(p);
            return p.isFinal();
        });
        return before - payments.size();
    }

    // ---------- Internals ----------

    /** Resolves time-based UPI outcomes lazily whenever a payment is read. */
    private void refresh(Payment p) {
        if (!"pending".equals(p.status)) return;
        long elapsed = clock.getAsLong() - p.startedAtMs;
        if ("collect".equals(p.upiFlow)) {
            switch (p.upiBehavior) {
                case "success" -> { if (elapsed >= 3_000) settle(p, "success"); }
                case "failure" -> { if (elapsed >= 3_000) settle(p, "upi_declined"); }
                case "pending" -> { if (elapsed >= 9_000) settle(p, "success"); }
                default -> { }
            }
            if ("pending".equals(p.status) && elapsed >= Payment.UPI_COLLECT_TTL_MS) settle(p, "upi_expired");
        } else if (elapsed >= Payment.UPI_QR_TTL_MS) {
            settle(p, "upi_expired");
        }
    }

    private void settle(Payment p, String outcomeKey) {
        TestData.Outcome o = TestData.OUTCOMES.get(outcomeKey);
        p.status = o.status();
        p.errorCode = o.code();
        p.errorReason = o.reason();
        if ("success".equals(o.status())) p.order.paid = true;
    }

    private Map<String, Object> view(Payment p) {
        return p.toMap(clock.getAsLong());
    }

    private Payment newPayment(Order order, String method, String[] contact) {
        Payment p = new Payment("pay_" + token(14), order, method, contact[0], contact[1]);
        payments.put(p.id, p);
        return p;
    }

    private Order openOrder(String clientId, Map<String, Object> b) {
        String orderId = str(b, "order_id");
        if (orderId.isEmpty()) throw ApiException.validation(Map.of("order_id", "An order is required."));
        Order o = orders.get(orderId);
        if (o == null || !o.clientId.equals(clientId)) throw ApiException.notFound("ORDER_NOT_FOUND", "Order not found.");
        if (o.paid) throw ApiException.conflict("ORDER_ALREADY_PAID", "This order has already been paid.");
        return o;
    }

    private Payment owned(String clientId, String id) {
        Payment p = payments.get(id);
        if (p == null || !p.order.clientId.equals(clientId)) throw ApiException.notFound("PAYMENT_NOT_FOUND", "Payment not found.");
        return p;
    }

    private static void requireStatus(Payment p, String status, String message) {
        if (!status.equals(p.status)) throw ApiException.conflict("INVALID_STATE", message);
    }

    /** Validates phone and email; returns {phone, email}. */
    private static String[] contact(Map<String, Object> b, Map<String, String> f) {
        String phone = Validators.normalizePhone(str(b, "phone"));
        String email = str(b, "email").toLowerCase(Locale.ROOT);
        putIfError(f, "phone", Validators.phoneError(phone));
        putIfError(f, "email", Validators.emailError(email));
        return new String[] {phone, email};
    }

    private static void putIfError(Map<String, String> f, String key, String error) {
        if (error != null) f.put(key, error);
    }

    private static String str(Map<String, Object> b, String key) {
        return b.get(key) instanceof String s ? s.trim() : "";
    }

    /** Like str() but without trimming (passwords). */
    private static String rawStr(Map<String, Object> b, String key) {
        return b.get(key) instanceof String s ? s : "";
    }

    private static BigDecimal parseAmount(Object raw, Map<String, String> f) {
        BigDecimal a = null;
        if (raw instanceof BigDecimal d) {
            a = d;
        } else if (raw instanceof String s) {
            try {
                a = new BigDecimal(s.trim().replace(",", ""));
            } catch (NumberFormatException ignored) {
                // falls through to the error below
            }
        }
        if (a == null) {
            f.put("amount", "Enter an amount, like 499 or 1250.50.");
        } else if (a.compareTo(MIN_AMOUNT) < 0) {
            f.put("amount", "The minimum amount is ₹1.");
        } else if (a.compareTo(MAX_AMOUNT) > 0) {
            f.put("amount", "The maximum amount in test mode is ₹5,00,000.");
        } else if (a.stripTrailingZeros().scale() > 2) {
            f.put("amount", "Use at most two decimal places.");
        } else {
            return a.setScale(2);
        }
        return null;
    }

    private String token(int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        return sb.toString();
    }
}
