package com.paykaro;

import com.sun.net.httpserver.HttpServer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Dependency-free end-to-end test: starts the real HTTP server in-process with a fake clock
 * (so the 3 s / 9 s / 20 s UPI timings run instantly) and exercises every flow over HTTP.
 * Run: java -cp out com.paykaro.SmokeTest
 */
public final class SmokeTest {
    static final AtomicLong NOW = new AtomicLong(1_700_000_000_000L);
    static final HttpClient HTTP = HttpClient.newHttpClient();
    static final List<String> FAILURES = new ArrayList<>();
    static final String A = "client_alpha_0001";
    static final String B = "client_bravo_0002";
    static final String PHONE = "9876501234";
    static final String EMAIL = "test.user@example.com";
    static String base;
    static int passed;

    record Res(int status, Map<String, Object> json, HttpHeaders headers, String raw) {}

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("paykaro-test");
        Path site = Files.createDirectories(root.resolve("site"));
        Files.writeString(site.resolve("index.html"), "<h1>PayKaro</h1>");
        Files.writeString(site.resolve(".secret"), "hidden");
        Files.writeString(root.resolve("outside.txt"), "outside");

        HttpServer strict = Main.start(0, site, Set.of("https://paykaro.vercel.app"), NOW::get);
        HttpServer open = Main.start(0, site, Set.of("*"), NOW::get);
        base = "http://127.0.0.1:" + strict.getAddress().getPort();
        try {
            basics();
            orderValidation();
            cardFlows();
            upiFlows();
            qrFlow();
            netbankingFlow();
            cancelFlow();
            isolationAndHistory();
            corsAndStatic(open.getAddress().getPort());
        } finally {
            strict.stop(0);
            open.stop(0);
        }
        System.out.println();
        System.out.println(passed + " checks passed, " + FAILURES.size() + " failed");
        if (!FAILURES.isEmpty()) {
            FAILURES.forEach(f -> System.out.println("  FAILED: " + f));
            System.exit(1);
        }
    }

    // ---------- Scenarios ----------

    static void basics() throws Exception {
        section("basics");
        Res r = call("GET", "/api/health", null, null);
        check(r.status == 200 && "ok".equals(r.json.get("status")), "health is ok");
        r = call("GET", "/api/test-data", null, null);
        check(r.status == 200 && list(r.json.get("cards")).size() == 11, "test-data lists 11 cards");
        check(call("POST", "/api/orders", null, Map.of("amount", 100)).status == 400, "missing X-Client-Id rejected");
        check(call("POST", "/api/orders", "short", Map.of("amount", 100)).status == 400, "short X-Client-Id rejected");
        check(call("GET", "/api/nope", A, null).status == 404, "unknown endpoint is 404");
        check(call("GET", "/api/orders", A, null).status == 405, "wrong method is 405");
        r = call("POST", "/api/orders", A, "{not json");
        check(r.status == 400 && "BAD_REQUEST".equals(err(r).get("code")), "malformed JSON is 400");
        r = call("POST", "/api/orders", A, "{\"x\":\"" + "a".repeat(20_000) + "\"}");
        check(r.status == 413, "oversized body is 413");
    }

    static void orderValidation() throws Exception {
        section("order validation");
        for (Object bad : new Object[] {"abc", 0, 0.5, 500001, "12.345", null}) {
            Res r = call("POST", "/api/orders", A, Map.of("amount", bad == null ? "" : bad, "payee", "Shop"));
            check(r.status == 400 && fields(r).containsKey("amount"), "amount " + bad + " rejected");
        }
        Res r = call("POST", "/api/orders", A, Map.of("amount", 100, "payee", ""));
        check(r.status == 400 && fields(r).containsKey("payee"), "empty payee rejected");
        r = call("POST", "/api/orders", A, Map.of("amount", 100, "payee", "x".repeat(41)));
        check(r.status == 400 && fields(r).containsKey("payee"), "41-char payee rejected");
        r = call("POST", "/api/orders", A, Map.of("amount", "1,250.50", "payee", "Brahmaputra Tea Traders"));
        check(r.status == 201 && "1250.50".equals(r.json.get("amount").toString()), "amount '1,250.50' accepted as 1250.50");
        check("Payment".equals(r.json.get("description")), "description defaults to Payment");
    }

    static void cardFlows() throws Exception {
        section("card flows");
        // success with one wrong OTP first
        String o = order(A, 1250);
        Res r = card(A, o, "4111111111111111");
        check(r.status == 201 && "requires_otp".equals(r.json.get("status")), "card payment starts at requires_otp");
        check(Integer.valueOf(3).equals(num(r.json.get("attempts_left"))), "3 OTP attempts available");
        check("Visa credit •••• 1111".equals(r.json.get("method_label")), "label shows network, type and last 4");
        check(!r.raw.contains("4111111111111111"), "response never contains the full card number");
        String pid = (String) r.json.get("id");
        r = call("POST", "/api/payments/" + pid + "/otp", A, Map.of("otp", "000000"));
        check(r.status == 400 && "INCORRECT_OTP".equals(err(r).get("code")) && Integer.valueOf(2).equals(num(err(r).get("attempts_left"))), "wrong OTP leaves 2 attempts");
        r = call("POST", "/api/payments/" + pid + "/otp", A, Map.of("otp", "12"));
        check(r.status == 400 && fields(r).containsKey("otp"), "short OTP is a validation error");
        r = call("POST", "/api/payments/" + pid + "/otp", A, Map.of("otp", "123456"));
        check(r.status == 200 && "success".equals(r.json.get("status")), "correct OTP completes the payment");
        r = call("POST", "/api/payments/" + pid + "/otp", A, Map.of("otp", "123456"));
        check(r.status == 409, "OTP on a finished payment is 409");
        r = card(A, o, "4111111111111111");
        check(r.status == 409 && "ORDER_ALREADY_PAID".equals(err(r).get("code")), "paid order can't be paid again");

        // each failure outcome, on fresh orders
        Map<String, String> outcomes = Map.of(
                "4000000000000002", "CARD_DECLINED",
                "4000000000009995", "INSUFFICIENT_FUNDS",
                "4000000000000069", "EXPIRED_CARD",
                "4000000000000127", "INCORRECT_CVV");
        for (var e : outcomes.entrySet()) {
            r = card(A, order(A, 500), e.getKey());
            String id = (String) r.json.get("id");
            r = call("POST", "/api/payments/" + id + "/otp", A, Map.of("otp", "123456"));
            check("failed".equals(r.json.get("status")) && e.getValue().equals(r.json.get("error_code")), e.getValue() + " outcome");
        }

        // three wrong OTPs
        r = card(A, order(A, 500), "5555555555554444");
        String id = (String) r.json.get("id");
        call("POST", "/api/payments/" + id + "/otp", A, Map.of("otp", "111111"));
        call("POST", "/api/payments/" + id + "/otp", A, Map.of("otp", "222222"));
        r = call("POST", "/api/payments/" + id + "/otp", A, Map.of("otp", "333333"));
        check(r.status == 200 && "AUTHENTICATION_FAILED".equals(r.json.get("error_code")), "3 wrong OTPs fail the payment");

        // other networks and card types
        for (String n : List.of("378282246310005", "6522000000000014", "5200828282828210")) {
            check(card(A, order(A, 100), n).status == 201, "test card " + n + " accepted");
        }

        // validation
        String o2 = order(A, 100);
        r = card(A, o2, "4242424242424242");
        check(r.status == 400 && String.valueOf(fields(r).get("number")).contains("Only test cards"), "non-test card is rejected");
        r = card(A, o2, "4111111111111112");
        check(r.status == 400 && String.valueOf(fields(r).get("number")).contains("isn’t valid"), "bad Luhn is rejected");
        r = card(A, o2, "9111111111111111");
        check(r.status == 400 && String.valueOf(fields(r).get("number")).contains("isn’t supported"), "unknown network is rejected");
        r = call("POST", "/api/payments/card", A, cardBody(o2, "4111111111111111", "01/20", "123", "Test User", PHONE, EMAIL));
        check(r.status == 400 && String.valueOf(fields(r).get("expiry")).contains("passed"), "expired expiry date rejected");
        r = call("POST", "/api/payments/card", A, cardBody(o2, "4111111111111111", expiry(), "12", "Test User", PHONE, EMAIL));
        check(r.status == 400 && fields(r).containsKey("cvv"), "2-digit CVV rejected");
        r = call("POST", "/api/payments/card", A, cardBody(o2, "378282246310005", expiry(), "123", "Test User", PHONE, EMAIL));
        check(r.status == 400 && fields(r).containsKey("cvv"), "Amex needs a 4-digit CVV");
        r = call("POST", "/api/payments/card", A, cardBody(o2, "378282246310005", expiry(), "1234", "Test User", PHONE, EMAIL));
        check(r.status == 201, "Amex with 4-digit CVV accepted");
        r = call("POST", "/api/payments/card", A, cardBody(o2, "4111111111111111", expiry(), "123", "T", PHONE, EMAIL));
        check(r.status == 400 && fields(r).containsKey("name"), "1-letter name rejected");
        for (String badPhone : List.of("1234567890", "98765", "9999999999", "9876543210", "")) {
            r = call("POST", "/api/payments/card", A, cardBody(o2, "4111111111111111", expiry(), "123", "Test User", badPhone, EMAIL));
            check(r.status == 400 && fields(r).containsKey("phone"), "phone '" + badPhone + "' rejected");
        }
        for (String badEmail : List.of("nodomain", "a@@b.com", "a b@x.com", "a@gmial.com", "a@b", "")) {
            r = call("POST", "/api/payments/card", A, cardBody(o2, "4111111111111111", expiry(), "123", "Test User", PHONE, badEmail));
            check(r.status == 400 && fields(r).containsKey("email"), "email '" + badEmail + "' rejected");
        }
        r = call("POST", "/api/payments/card", A, cardBody(o2, "4111111111111111", expiry(), "123", "Test User", "+91 98765 01234", "Test.User@Example.COM"));
        check(r.status == 201 && "+919876501234".equals(m(r.json.get("contact")).get("phone"))
                && "test.user@example.com".equals(m(r.json.get("contact")).get("email")), "+91 phone and mixed-case email are normalised");
        r = call("POST", "/api/payments/card", A, cardBody("order_UNKNOWN", "4111111111111111", expiry(), "123", "Test User", PHONE, EMAIL));
        check(r.status == 404, "unknown order is 404");
    }

    static void upiFlows() throws Exception {
        section("UPI collect flows");
        Res r = upi(A, order(A, 300), "success@paykaro");
        String id = (String) r.json.get("id");
        check(r.status == 201 && "pending".equals(r.json.get("status")) && Integer.valueOf(20).equals(num(r.json.get("expires_in"))), "UPI starts pending with expires_in 20");
        NOW.addAndGet(2_000);
        check("pending".equals(get(A, id).json.get("status")), "success@ still pending at 2 s");
        NOW.addAndGet(1_000);
        r = get(A, id);
        check("success".equals(r.json.get("status")), "success@ succeeds at 3 s");

        r = upi(A, order(A, 300), "failure@paykaro");
        id = (String) r.json.get("id");
        NOW.addAndGet(3_000);
        r = get(A, id);
        check("failed".equals(r.json.get("status")) && "UPI_DECLINED".equals(r.json.get("error_code")), "failure@ declines at 3 s");

        r = upi(A, order(A, 300), "pending@paykaro");
        id = (String) r.json.get("id");
        NOW.addAndGet(8_000);
        check("pending".equals(get(A, id).json.get("status")), "pending@ still pending at 8 s");
        NOW.addAndGet(1_000);
        check("success".equals(get(A, id).json.get("status")), "pending@ succeeds at 9 s");

        r = upi(A, order(A, 300), "timeout@paykaro");
        id = (String) r.json.get("id");
        NOW.addAndGet(19_000);
        r = get(A, id);
        check("pending".equals(r.json.get("status")) && Integer.valueOf(1).equals(num(r.json.get("expires_in"))), "timeout@ pending at 19 s with 1 s left");
        NOW.addAndGet(1_000);
        r = get(A, id);
        check("failed".equals(r.json.get("status")) && "UPI_REQUEST_EXPIRED".equals(r.json.get("error_code")), "timeout@ expires at 20 s");

        r = upi(A, order(A, 300), "nobody@paykaro");
        check(r.status == 400 && String.valueOf(fields(r).get("vpa")).contains("isn’t registered"), "unregistered UPI ID rejected");
        r = upi(A, order(A, 300), "not a vpa");
        check(r.status == 400 && String.valueOf(fields(r).get("vpa")).contains("valid UPI ID"), "malformed UPI ID rejected");
        r = upi(A, order(A, 300), "SUCCESS@PayKaro");
        check(r.status == 201, "UPI ID is case-insensitive");
    }

    static void qrFlow() throws Exception {
        section("UPI QR flow");
        String o = order(A, 700);
        Res r = call("POST", "/api/payments/upi-qr", A, Map.of("order_id", o, "phone", PHONE, "email", EMAIL));
        String id = (String) r.json.get("id");
        check(r.status == 201 && "pending".equals(r.json.get("status")) && !r.json.containsKey("expires_in"), "QR payment starts pending");
        r = call("POST", "/api/payments/" + id + "/simulate", A, Map.of("result", "maybe"));
        check(r.status == 400, "simulate rejects an unknown result");
        r = call("POST", "/api/payments/" + id + "/simulate", A, Map.of("result", "failure"));
        check("UPI_DECLINED".equals(r.json.get("error_code")), "simulated failure is UPI_DECLINED");
        r = call("POST", "/api/payments/upi-qr", A, Map.of("order_id", o, "phone", PHONE, "email", EMAIL));
        id = (String) r.json.get("id");
        r = call("POST", "/api/payments/" + id + "/simulate", A, Map.of("result", "success"));
        check("success".equals(r.json.get("status")), "simulated success succeeds");
        // QR payments expire after 5 minutes
        r = call("POST", "/api/payments/upi-qr", A, Map.of("order_id", order(A, 700), "phone", PHONE, "email", EMAIL));
        id = (String) r.json.get("id");
        NOW.addAndGet(300_000);
        check("UPI_REQUEST_EXPIRED".equals(get(A, id).json.get("error_code")), "QR payment expires after 5 minutes");
        // simulate is QR-only
        r = upi(A, order(A, 300), "timeout@paykaro");
        r = call("POST", "/api/payments/" + r.json.get("id") + "/simulate", A, Map.of("result", "success"));
        check(r.status == 409, "simulate on a collect payment is 409");
    }

    static void netbankingFlow() throws Exception {
        section("net banking flow");
        String o = order(A, 900);
        Res r = call("POST", "/api/payments/netbanking", A, Map.of("order_id", o, "bank_id", "nope", "phone", PHONE, "email", EMAIL));
        check(r.status == 400 && fields(r).containsKey("bank_id"), "unknown bank rejected");
        r = call("POST", "/api/payments/netbanking", A, Map.of("order_id", o, "bank_id", "harbor", "phone", PHONE, "email", EMAIL));
        String id = (String) r.json.get("id");
        check(r.status == 201 && "requires_bank_auth".equals(r.json.get("status")) && "Net banking, Harbor National".equals(r.json.get("method_label")), "net banking starts at requires_bank_auth");
        r = call("POST", "/api/payments/" + id + "/bank/decision", A, Map.of("authorize", true));
        check(r.status == 409, "decision before login is 409");
        r = call("POST", "/api/payments/" + id + "/bank/login", A, Map.of("user", "testuser", "password", "wrong"));
        check(r.status == 401 && "INVALID_BANK_CREDENTIALS".equals(err(r).get("code")), "wrong bank password is 401");
        r = call("POST", "/api/payments/" + id + "/bank/login", A, Map.of("user", "testuser", "password", "test123"));
        check(r.status == 200 && Boolean.TRUE.equals(r.json.get("bank_authenticated")), "correct bank login authenticates");
        r = call("POST", "/api/payments/" + id + "/bank/decision", A, Map.of("authorize", "yes"));
        check(r.status == 400, "decision needs a boolean");
        r = call("POST", "/api/payments/" + id + "/bank/decision", A, Map.of("authorize", false));
        check("BANK_REJECTED".equals(r.json.get("error_code")), "rejecting gives BANK_REJECTED");
        r = call("POST", "/api/payments/netbanking", A, Map.of("order_id", o, "bank_id", "saffron", "phone", PHONE, "email", EMAIL));
        id = (String) r.json.get("id");
        call("POST", "/api/payments/" + id + "/bank/login", A, Map.of("user", "testuser", "password", "test123"));
        r = call("POST", "/api/payments/" + id + "/bank/decision", A, Map.of("authorize", true));
        check("success".equals(r.json.get("status")), "authorizing succeeds");
    }

    static void cancelFlow() throws Exception {
        section("cancel");
        Res r = card(A, order(A, 150), "4111111111111111");
        String id = (String) r.json.get("id");
        r = call("POST", "/api/payments/" + id + "/cancel", A, null);
        check("PAYMENT_CANCELLED".equals(r.json.get("error_code")), "cancel gives PAYMENT_CANCELLED");
        r = call("POST", "/api/payments/" + id + "/cancel", A, null);
        check(r.status == 409, "cancelling twice is 409");
        r = call("POST", "/api/payments/" + id + "/otp", A, Map.of("otp", "123456"));
        check(r.status == 409, "OTP after cancel is 409");
        String o = order(A, 150);
        r = card(A, o, "4000000000000002");
        call("POST", "/api/payments/" + r.json.get("id") + "/cancel", A, null);
        check(card(A, o, "4111111111111111").status == 201, "a cancelled attempt can be retried on the same order");
    }

    static void isolationAndHistory() throws Exception {
        section("isolation and history");
        String o = order(B, 111);
        Res r = card(B, o, "4111111111111111");
        String id = (String) r.json.get("id");
        check(get(A, id).status == 404, "another client can't read my payment");
        check(call("POST", "/api/payments/" + id + "/cancel", A, null).status == 404, "another client can't cancel my payment");
        check(card(A, o, "4111111111111111").status == 404, "another client can't pay on my order");
        call("POST", "/api/payments/" + id + "/otp", B, Map.of("otp", "123456"));

        r = call("GET", "/api/payments", B, null);
        List<Object> hb = historyOf(r);
        check(hb.size() == 1 && "success".equals(m(hb.get(0)).get("status")), "client B history has exactly its one payment");
        List<Object> ha = historyOf(call("GET", "/api/payments", A, null));
        check(ha.size() > 5 && ha.stream().allMatch(p -> !"pending".equals(m(p).get("status")) && !"requires_otp".equals(m(p).get("status"))), "history lists completed payments only");
        boolean sorted = true;
        for (int i = 1; i < ha.size(); i++) {
            sorted &= String.valueOf(m(ha.get(i - 1)).get("created_at")).compareTo(String.valueOf(m(ha.get(i)).get("created_at"))) >= 0;
        }
        check(sorted, "history is newest first");
        r = call("DELETE", "/api/payments", B, null);
        check(r.status == 200 && Integer.valueOf(1).equals(num(r.json.get("cleared"))), "DELETE clears my history");
        check(historyOf(call("GET", "/api/payments", B, null)).isEmpty(), "history empty after clear");
        check(!historyOf(call("GET", "/api/payments", A, null)).isEmpty(), "clearing B leaves A's history alone");
    }

    static void corsAndStatic(int openPort) throws Exception {
        section("CORS and static files");
        Res r = call("OPTIONS", "/api/orders", null, null, "Origin", "https://paykaro.vercel.app", "Access-Control-Request-Method", "POST");
        check(r.status == 204 && "https://paykaro.vercel.app".equals(r.headers.firstValue("access-control-allow-origin").orElse(null)), "preflight allows the configured origin");
        check(r.headers.firstValue("access-control-allow-headers").orElse("").contains("X-Client-Id"), "preflight allows X-Client-Id");
        r = call("OPTIONS", "/api/orders", null, null, "Origin", "https://evil.example");
        check(r.headers.firstValue("access-control-allow-origin").isEmpty(), "other origins get no CORS header");
        r = call("GET", "/api/health", null, null, "Origin", "https://paykaro.vercel.app");
        check("https://paykaro.vercel.app".equals(r.headers.firstValue("access-control-allow-origin").orElse(null)), "GET carries the CORS header");

        String saved = base;
        base = "http://127.0.0.1:" + openPort;
        r = call("GET", "/api/health", null, null, "Origin", "https://anything.example");
        check("*".equals(r.headers.firstValue("access-control-allow-origin").orElse(null)), "wildcard mode answers *");
        base = saved;

        r = call("GET", "/", null, null);
        check(r.status == 200 && r.raw.contains("PayKaro") && r.headers.firstValue("content-type").orElse("").startsWith("text/html"), "GET / serves index.html");
        check(call("GET", "/.secret", null, null).status == 404, "dotfiles are not served");
        check(call("GET", "/../outside.txt", null, null).status == 404, "path traversal is blocked");
        check(call("GET", "/%2e%2e/outside.txt", null, null).status == 404, "encoded path traversal is blocked");
        check(call("GET", "/missing.js", null, null).status == 404, "missing file is 404");
        check(call("POST", "/", null, "{}").status == 405, "POST to a static path is 405");
    }

    // ---------- Helpers ----------

    static void section(String name) {
        System.out.println("\n== " + name);
    }

    static void check(boolean ok, String name) {
        if (ok) {
            passed++;
            System.out.println("  PASS  " + name);
        } else {
            FAILURES.add(name);
            System.out.println("  FAIL  " + name);
        }
    }

    static Res call(String method, String path, String client, Object body, String... extra) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(10));
        if (client != null) b.header("X-Client-Id", client);
        for (int i = 0; i + 1 < extra.length; i += 2) b.header(extra[i], extra[i + 1]);
        b.header("Content-Type", "application/json");
        HttpRequest.BodyPublisher pub = body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body instanceof String s ? s : Json.write(body));
        HttpResponse<String> r = HTTP.send(b.method(method, pub).build(), HttpResponse.BodyHandlers.ofString());
        Map<String, Object> json = null;
        if (r.body() != null && r.body().startsWith("{")) {
            try {
                json = Json.parseObject(r.body());
            } catch (IllegalArgumentException ignored) {
                // leave json null
            }
        }
        return new Res(r.statusCode(), json, r.headers(), r.body());
    }

    static String order(String client, Object amount) throws Exception {
        Res r = call("POST", "/api/orders", client, Map.of("amount", amount, "payee", "Brahmaputra Tea Traders", "description", "Assam sampler"));
        if (r.status != 201) throw new IllegalStateException("order failed: " + r.raw);
        return (String) r.json.get("id");
    }

    static String expiry() {
        YearMonth ym = YearMonth.now().plusYears(3);
        return String.format("%02d/%02d", ym.getMonthValue(), ym.getYear() % 100);
    }

    static Map<String, Object> cardBody(String order, String number, String exp, String cvv, String name, String phone, String email) {
        return Map.of("order_id", order, "number", number, "expiry", exp, "cvv", cvv, "name", name, "phone", phone, "email", email);
    }

    static Res card(String client, String order, String number) throws Exception {
        String cvv = number.startsWith("37") ? "1234" : "123";
        return call("POST", "/api/payments/card", client, cardBody(order, number, expiry(), cvv, "Test User", PHONE, EMAIL));
    }

    static Res upi(String client, String order, String vpa) throws Exception {
        return call("POST", "/api/payments/upi", client, Map.of("order_id", order, "vpa", vpa, "phone", PHONE, "email", EMAIL));
    }

    static Res get(String client, String id) throws Exception {
        return call("GET", "/api/payments/" + id, client, null);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> m(Object o) {
        return (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    static List<Object> list(Object o) {
        return (List<Object>) o;
    }

    static Map<String, Object> err(Res r) {
        return m(r.json.get("error"));
    }

    static Map<String, Object> fields(Res r) {
        return r.json != null && r.json.get("error") != null && err(r).get("fields") != null ? m(err(r).get("fields")) : Map.of();
    }

    static Integer num(Object o) {
        return o == null ? null : ((Number) o).intValue();
    }

    static List<Object> historyOf(Res r) {
        return list(Json.parseObject("{\"x\":" + r.raw + "}").get("x"));
    }
}
