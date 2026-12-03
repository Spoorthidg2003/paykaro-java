# PayKaro — Project Explainer

A complete guide to what this project is, how it works, why it was built this way, and interview questions you can expect.

---

## What Is PayKaro?

PayKaro is a **fake payment gateway** — it looks and behaves like a real payment system (like Razorpay or PayU), but no real money ever moves. It is built for:

- **Learning** — developers can study how payment flows work without touching real bank systems
- **Test automation** — QA engineers can write automated tests against a realistic API without worrying about charges or rate limits

Think of it like a flight simulator. It is not a real plane, but it teaches you everything you need to know to fly one.

---

## Tech Stack (What Was Used and Why)

| Technology | What it is | Why it was chosen |
| --- | --- | --- |
| **Java 21** | The programming language | Mature, widely used in Indian fintech, strong typing catches bugs early |
| **Spring Boot 3.3** | A framework that handles the boring parts of building a web server | Saves hundreds of lines of setup code; industry standard |
| **Maven** | A build tool | Downloads dependencies, compiles code, runs tests with one command |
| **Jackson** | A library that converts Java objects to/from JSON | Spring Boot includes it by default; handles all the JSON the API sends and receives |
| **JUnit 5** | A testing framework | Lets us write automated checks that verify the app works correctly |

### What Was the Original Stack?

The project originally used **raw Java** — a built-in HTTP server (`com.sun.net.httpserver`) with zero external libraries, and even a hand-written JSON parser. That is very unusual. It was later converted to Spring Boot because:

- Spring Boot is what real companies use
- It handles errors, CORS, request parsing, and JSON automatically
- Much easier to extend and maintain

---

## How the Project Is Structured

```
paykaro-java/
  src/main/java/com/paykaro/
    PaykaroApplication.java       Starts the app, defines the clock
    controller/                   Handles incoming HTTP requests
      OrderController.java        Health check, test data, create/get orders
      PaymentController.java      All payment endpoints (card, UPI, net banking)
      ClientIds.java              Validates the X-Client-Id header
    service/
      PaymentService.java         All business logic lives here
    model/
      Payment.java                Represents a single payment
      Order.java                  Represents a single order
    exception/
      ApiException.java           A custom error that carries HTTP status + code
      GlobalExceptionHandler.java Catches all errors and returns clean JSON
    config/
      CorsConfig.java             Allows the browser to call the API
      BodySizeFilter.java         Rejects requests larger than 16KB
    TestData.java                 Hardcoded test cards, UPI IDs, OTP
    Validators.java               Phone, email, card number, expiry validation
  src/main/resources/
    static/                       The frontend (HTML + JS checkout page)
    application.properties        Configuration (port, allowed origins, Jackson settings)
  src/test/java/com/paykaro/
    SmokeTest.java                End-to-end tests that run the full app
  docs/                           This folder — guides and explainers
  Dockerfile                      Instructions for packaging the app as a container
```

---

## How a Payment Works (End to End)

Here is what happens when someone pays on the checkout page:

### 1. Create an Order
The frontend calls `POST /api/orders` with an amount, payee name, and description. The server creates an **Order** object in memory and returns an order ID like `ord_abc123`.

### 2. Start a Payment
The user picks a payment method (card, UPI, net banking) and submits their details. The server creates a **Payment** object linked to that order and returns a payment ID.

### 3. The State Machine
Every payment moves through a series of states. Think of it like a checklist:

```
created
  ↓
requires_otp       (card payments — user must enter OTP)
  ↓
success / failed

created
  ↓
requires_bank_auth  (net banking — user logs in, then approves/rejects)
  ↓
success / failed

created
  ↓
pending             (UPI — waiting for the user to approve on their UPI app)
  ↓
success / failed / timeout
```

### 4. Polling
For UPI, the frontend keeps calling `GET /api/payments/{id}` every few seconds to check if the status changed. The server resolves the outcome based on how much time has passed — it does not actually talk to any bank.

### 5. Order Marked as Paid
When a payment reaches `success`, the linked order's status changes from `created` to `paid`.

---

## Key Design Decisions (Why Things Were Done This Way)

### Why Spring Boot?
Spring Boot handles HTTP routing, JSON parsing, error handling, CORS, and more out of the box. Without it, you would write hundreds of lines just to get a basic server running. It is also the most common choice in Indian backend engineering teams.

### Why In-Memory Storage (No Database)?
PayKaro stores everything in Java's memory (using `HashMap`). When the server restarts, all data is gone. This was a deliberate choice because:
- Zero setup — no database to install or configure
- Fast — no network calls to a database
- Simple — fits the purpose of a learning/testing tool

The maps are bounded (max 2000 orders, 4000 payments) using LRU eviction so the server does not run out of memory over time.

### Why `synchronized` Methods?
Java can handle multiple requests at the same time (concurrently). Without synchronization, two requests could read and write the same payment simultaneously and corrupt the data. The `synchronized` keyword ensures only one request touches the payment store at a time.

### Why a Fake Clock in Tests?
The UPI payment outcome depends on how much time has passed (success at 3 seconds, timeout at 20 seconds). In tests, we cannot actually wait 20 seconds. So the clock is an injectable dependency — tests swap in a fake clock they can fast-forward manually without waiting real time.

### Why `GlobalExceptionHandler`?
Instead of writing try-catch in every controller method, one central handler catches all errors and formats them consistently:
```json
{ "error": { "code": "ORDER_NOT_FOUND", "message": "Order not found." } }
```
This means every error across the whole API looks the same.

### Why Apache HttpClient in Tests?
Java's built-in HTTP client (`HttpURLConnection`) blocks the `Origin` header — it strips it from outgoing requests. For CORS tests that check whether the server correctly handles cross-origin requests, we need a client that actually sends `Origin`. Apache HttpClient 5 does this correctly.

### Why BigDecimal for Amounts?
Financial amounts must never be stored as `float` or `double` because floating-point arithmetic is imprecise. For example, `0.1 + 0.2 = 0.30000000000000004` in many languages. `BigDecimal` stores exact decimal values — critical for money.

### Why CORS Config?
Browsers block JavaScript from calling APIs on a different domain by default (a security rule called Same-Origin Policy). CORS (Cross-Origin Resource Sharing) is the standard way a server says "I allow requests from this website". The config allows the frontend on Vercel to call the API hosted elsewhere.

### Why a Body Size Filter?
To prevent someone from sending a 1 GB request body and crashing the server. The filter rejects any request body larger than 16 KB before Spring even tries to parse it.

### Why the `X-Client-Id` Header?
The app has no login system. Instead, each browser generates a random ID and sends it with every request. The server uses this to separate one user's payments from another's — you only see your own history.

---

## The API at a Glance

| Method | Path | What it does |
| --- | --- | --- |
| GET | `/api/health` | Check if the server is running |
| GET | `/api/test-data` | Get test card numbers, UPI IDs, OTP |
| POST | `/api/orders` | Create a new order (amount, payee, description) |
| GET | `/api/orders/{id}` | Check if an order is paid |
| POST | `/api/payments/card` | Start a card payment |
| POST | `/api/payments/upi` | Start a UPI payment |
| POST | `/api/payments/upi-qr` | Start a UPI QR code payment |
| POST | `/api/payments/netbanking` | Start a net banking payment |
| POST | `/api/payments/{id}/otp` | Submit OTP for a card payment |
| POST | `/api/payments/{id}/bank/login` | Log in to the bank for net banking |
| POST | `/api/payments/{id}/bank/decision` | Approve or reject the net banking payment |
| POST | `/api/payments/{id}/cancel` | Cancel an in-flight payment |
| GET | `/api/payments/{id}` | Get payment status |
| GET | `/api/payments` | List your completed payments |
| DELETE | `/api/payments` | Clear your payment history |

---

## Interview Questions and Answers

These are questions you are likely to be asked if you present this project in an interview, explained simply.

---

### General / Architecture

**Q: What is this project and why did you build it?**

PayKaro is a dummy payment gateway that simulates how real payment systems work — card payments, UPI, net banking, OTP flows. I built it to understand how backend APIs for fintech are structured, and to practice writing automated tests against a realistic system.

---

**Q: Why Spring Boot and not Node.js or Python?**

Java with Spring Boot is the dominant choice in Indian banking and fintech companies. I wanted to learn the stack that is actually used in production at companies like NPCI, Razorpay, Juspay, and most banks. Spring Boot also gives you a lot for free — routing, error handling, JSON conversion — so you can focus on business logic.

---

**Q: Why is there no database?**

For a learning and testing tool, a database adds unnecessary complexity — you would need to install it, configure it, run migrations. Everything is in-memory, which resets on restart. For a real payment system you would absolutely use a database, with transactions to ensure data consistency.

---

**Q: How does the app handle multiple users at the same time?**

The payment store (a HashMap) is a shared resource. If two requests hit it simultaneously without coordination, data can get corrupted — a classic race condition. All the methods that read or write the store are marked `synchronized`, which means Java lets only one thread enter at a time, like a queue at a single-window counter.

---

**Q: What is a state machine and why does payment use one?**

A state machine is a way to model something that can only be in one state at a time and moves between states in a defined order. A payment starts as `created`, moves to `requires_otp` (for card), then ends at `success` or `failed`. You cannot go backwards (a failed payment cannot become pending again). This makes the logic predictable and easy to reason about.

---

### Spring Boot Specific

**Q: What is `@RestControllerAdvice` and why did you use it?**

It is a Spring annotation that marks a class as a global error handler. Any exception thrown anywhere in the app gets caught here and converted into a clean JSON error response. Without it, you would need try-catch in every controller method and risk different error formats across endpoints.

---

**Q: What is CORS and why is it needed here?**

CORS (Cross-Origin Resource Sharing) is a browser security rule. When the frontend is hosted on `paykaro.vercel.app` and the API is on a different domain, the browser blocks the request by default. The server must explicitly say it allows that origin by sending the right response headers. `CorsConfig.java` configures this in Spring.

---

**Q: How did you inject a fake clock into tests?**

The real clock is defined as a `@Bean` that returns `System::currentTimeMillis`. In tests, a `@TestConfiguration` class defines a replacement bean that returns a value from an `AtomicLong` we control. With `spring.main.allow-bean-definition-overriding=true`, Spring uses the test version. The tests then advance the clock manually to simulate time passing — no actual waiting needed.

---

**Q: What is `OncePerRequestFilter` and why did you use it for body size?**

`OncePerRequestFilter` is a Spring class for writing filters that run exactly once per HTTP request. We use it to check the `Content-Length` header before the request body reaches any controller. If it is over 16 KB, we immediately reject it with a 413 error. This protects the server from oversized payloads.

---

### Java Specific

**Q: Why BigDecimal for the payment amount instead of double?**

Floating-point types (`float`, `double`) cannot represent many decimal numbers exactly. `0.1 + 0.2` in Java gives `0.30000000000000004`. For money, even a tiny rounding error is unacceptable. `BigDecimal` stores exact decimal values and is the standard for financial calculations in Java.

---

**Q: What is `synchronized` and when would you not use it?**

`synchronized` makes a method thread-safe by allowing only one thread to execute it at a time. It is simple and correct but can become a bottleneck if many threads are waiting. In a high-traffic production system you might use `java.util.concurrent` locks, database-level transactions, or a proper database with optimistic locking instead.

---

**Q: What is LRU eviction and why did you add it to the maps?**

LRU stands for Least Recently Used. The orders and payments maps are bounded — when they hit their limit (2000 orders, 4000 payments), the entry that was used least recently is automatically removed. This prevents the server from consuming unlimited memory over time. It is implemented using Java's `LinkedHashMap` with `accessOrder = true`.

---

### Testing

**Q: What kind of tests does this project have?**

End-to-end integration tests in `SmokeTest.java`. They start the full Spring Boot application on a random port and make real HTTP calls through all the payment flows — card, UPI, net banking, cancel, history, CORS. There are no unit tests or mocks — the tests hit the actual running application, so they catch real bugs.

---

**Q: Why are the tests ordered with `@Order`?**

The tests share one running server instance, and the server is stateful — a payment created in test 2 is checked in test 3. `@TestMethodOrder(MethodOrderer.OrderAnnotation.class)` guarantees the tests run in a specific sequence, so each one can rely on the state left by the previous one.

---

**Q: Why does the CORS test need Apache HttpClient?**

Java's built-in `HttpURLConnection` (which `TestRestTemplate` uses by default) intentionally blocks the `Origin` header — Java considers it a restricted header for security reasons and strips it before sending the request. Apache HttpClient does not have this restriction, so it actually sends the `Origin` header, allowing the CORS test to work correctly.

---

### Deployment

**Q: What is Docker and why does this project have a Dockerfile?**

Docker packages the app and everything it needs (Java, dependencies) into a single self-contained unit called an image. Anyone with Docker can run the app with one command without installing Java or Maven. The Dockerfile uses a two-stage build — one stage compiles the code, another runs it — keeping the final image small.

**Q: How would you make this production-ready?**

- Replace in-memory storage with a database (PostgreSQL) with proper transactions
- Add authentication (JWT or OAuth2) instead of the simple client ID header
- Add structured logging and monitoring (not just `e.printStackTrace()`)
- Use a secrets manager for sensitive config instead of environment variables
- Add rate limiting per client
- Write proper unit tests in addition to integration tests
- Set up CI/CD to run tests automatically on every code push
