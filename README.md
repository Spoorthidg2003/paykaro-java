# PayKaro

A dummy payment gateway for learning and test automation. Spring Boot 3 backend plus a single-page checkout UI. Only test credentials work; nothing real is charged or stored.

## Run locally

```
./run.sh          # builds with Maven and starts on http://localhost:8080
./test.sh         # runs the Spring Boot test suite
```

Needs JDK 21 and Maven 3.9+. The server also serves the frontend, so one process is the whole app.

## Layout

```
src/main/java/com/paykaro/
  PaykaroApplication.java       Spring Boot entry point, clock bean
  controller/                   OrderController, PaymentController, ClientIds
  service/PaymentService.java   Business logic and state machine
  model/                        Payment, Order
  exception/                    ApiException, GlobalExceptionHandler
  config/                       CorsConfig, BodySizeFilter
  TestData.java, Validators.java
src/main/resources/
  static/                       Frontend (index.html, config.js)
  application.properties
src/test/java/com/paykaro/
  SmokeTest.java                End-to-end test with fake clock via @TestConfiguration
pom.xml
Dockerfile
```

## API

All calls need an `X-Client-Id` header (8 to 64 letters, digits, `-`, `_`). The browser generates one and keeps it, so each visitor sees only their own payments. Errors look like `{"error":{"code","message","fields"?}}`.

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/health` | Liveness |
| GET | `/api/test-data` | Test cards, UPI IDs, OTP, bank login |
| POST | `/api/orders` | `{amount, payee, description}` |
| GET | `/api/orders/{id}` | Order status (`created` or `paid`) |
| POST | `/api/payments/card` | `{order_id, number, expiry, cvv, name, phone, email}` then OTP |
| POST | `/api/payments/upi` | `{order_id, vpa, phone, email}`, then poll `GET /api/payments/{id}` |
| POST | `/api/payments/upi-qr` | `{order_id, phone, email}`, then `/simulate {result: success\|failure}` |
| POST | `/api/payments/netbanking` | `{order_id, bank_id, phone, email}` |
| POST | `/api/payments/{id}/otp` | `{otp}` (123456; 3 wrong tries fail it) |
| POST | `/api/payments/{id}/bank/login` | `{user, password}` (testuser / test123) |
| POST | `/api/payments/{id}/bank/decision` | `{authorize: true\|false}` |
| POST | `/api/payments/{id}/cancel` | Cancel an in-flight payment |
| GET | `/api/payments/{id}` | Status (UPI resolves by elapsed time: success@ 3s, failure@ 3s, pending@ 9s, timeout@ expires at 20s) |
| GET / DELETE | `/api/payments` | Completed payment history / clear it |

Card numbers are validated and then discarded. Only network, type and last 4 digits are kept, and nothing sensitive is logged. Data is in memory and resets on restart.

## Deploy

Vercel cannot run a Java server, so host the backend elsewhere and keep the frontend wherever you like.

**Option A, one service (simplest):** deploy the repo as a Docker web service (Render, Railway, Fly.io, any VPS). It serves the UI and the API from the same URL. Leave `src/main/resources/static/config.js` as is.

**Option B, keep Vercel for the UI:**
1. Deploy the backend from this `Dockerfile` and set `ALLOWED_ORIGIN` to your Vercel URL, for example `https://paykaro.vercel.app` (comma-separate several).
2. In `src/main/resources/static/config.js` set `window.PAYKARO_API_BASE = "https://your-backend-url"`.
3. Push the `src/main/resources/static/` contents to the GitHub repo Vercel deploys from.

Environment variables: `PORT` (8080), `ALLOWED_ORIGIN` (default `*`).

Free tiers usually sleep idle services, so the first request can take up to a minute (the UI shows a "waking up" message). Check your host's current free-tier terms for Docker support and limits.
