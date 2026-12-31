# Technical Audit — AquaFlow (pre-upgrade, commit 17596f0)

Scope: every Java class, template, config file, Dockerfile and the build. Severity: **P0** = security/data-loss/money bug, **P1** = broken feature, **P2** = quality/performance.

## 1. Security

| # | Sev | Finding | Where |
|---|-----|---------|-------|
| S1 | P0 | **Price tampering** – `pricePerLitre` is read from the browser form and used to compute `totalPrice`. Anyone can order water at ₵0.01. | `OrderController.placeOrder` |
| S2 | P0 | **No role authorization** – every authenticated user can open supplier pages and call `/orders/confirm/{id}` and `/orders/update-status/{id}`. | `SecurityConfig` |
| S3 | P0 | **IDOR** – any supplier (or customer) can confirm/deliver/cancel any order by ID; no ownership check. | `OrderController`, `OrderService` |
| S4 | P0 | **Password-hash leak** – `/orders/supplier/{id}/delivered` returns JPA `Order` entities as JSON → `consumer.password` (BCrypt hash), email, phone are serialized. Also causes infinite recursion `Supplier.reviews ↔ Review.supplier`. | `ReviewController` |
| S5 | P0 | **CSRF disabled** globally and logout is a GET link (CSRF-able logout, order status changes). | `SecurityConfig` |
| S6 | P0 | **Unrestricted file upload** – any extension (e.g. `.html`, `.svg` with script) is stored and served from `/uploads/**` (stored XSS); NPE when filename has no dot; no size limit. | `SupplierProfileController` |
| S7 | P1 | `/orders/filter-by-price` lets any user list **all** orders of all customers (and renders a non-existent template). | `OrderController` |
| S8 | P1 | Reviews can be posted for any supplier without ever ordering; duplicate check only runs for *unverified* reviews (logic inverted). | `ReviewService` |
| S9 | P1 | No password policy, no login throttling, no security headers. | — |
| S10 | P1 | TRACE logging of SQL bind parameters and DEBUG security logs in the production profile (leaks personal data to logs). | `application-postgres.properties` |
| S11 | P2 | Root DB user with empty password committed in config. | `application-mysql.properties` |

## 2. Correctness / business logic

| # | Sev | Finding |
|---|-----|---------|
| B1 | P1 | `${DATABASE_URL#postgresql://}` is shell syntax, not Spring – resolves to `jdbc:postgresql:////` (production DB URL is broken). |
| B2 | P1 | Spring Boot `3.3.4-SNAPSHOT` + Java 22 – non-reproducible build, local JDK is 21; `.mvn/wrapper/maven-wrapper.properties` was saved as `.txt` so `mvnw` fails. `openjdk:22` Docker image is deprecated. |
| B3 | P1 | Order-history status badges compare an enum with a string in SpEL → always false → every order shows the red "cancelled" colour. |
| B4 | P1 | Star rating uses `#numbers.sequence(1, 0)` for unrated suppliers → renders 2 stars for 0 rating. |
| B5 | P1 | "Order success" page shows the user's most recent order by timestamp rather than the order just placed. |
| B6 | P1 | `findTop5BySupplierIdOrderByCreatedAtDesc` has a custom `@Query` without a limit → returns all reviews. |
| B7 | P1 | Customers cannot cancel orders; no "out for delivery" state; no delivery date, only a time-of-day. |
| B8 | P1 | Address is a single free-text box: no landmark, area, GhanaPost GPS or phone for the rider. |
| B9 | P1 | No payment handling at all (no method, status, or reconciliation). |
| B10 | P2 | Money stored as `double`; totals not rounded. Promotion discount applied to orders without the customer entering a code. |
| B11 | P2 | N+1 queries on the customer dashboard (reviews loaded per supplier). |
| B12 | P2 | Dashboard shows "Preferred Supplier ID: 3" instead of the supplier name. |
| B13 | P2 | `@RestController` on the main class; unused WebFlux, duplicate validation and mail dependencies; dead `SupplierService.updateSupplierProfile`. |
| B14 | P2 | No tests besides an empty context test. |

## 3. Frontend / UX

- Every page loads **Tailwind 2 full CDN build (~2.9 MB uncompressed)** or Bootstrap + Font Awesome + jQuery: on 3G in Teshie that is 10–30 s before first paint and burns data bundles.
- Infinite "water-drop" emoji animations, hover-scale on every button, glass-blur panels, gradient backgrounds – generic and costly on low-end Android GPUs.
- Wide data tables that overflow on 360 px screens; no bottom navigation; touch targets below 44 px.
- Water is sold "per litre" only – does not match how Ghanaians buy water (bags of sachet "pure water", bottle packs, 18.9 L dispenser refills, polytank/tanker fills).
- No guest checkout: a first-time customer must create an account with e-mail before seeing a price.
- Ratings require a numeric input; review order dropdown depended on jQuery.

## 4. Priorities

1. **P0 security & money**: server-side pricing, role + ownership authorization, CSRF, safe uploads, DTOs instead of entity JSON.
2. **Build/deploy**: stable Boot release, Java 21, working Postgres URL, quiet production logging, health endpoint.
3. **Domain**: product catalogue with stock, order line items, delivery zones/fees, landmark addresses, schedule, payment state, order events (tracking).
4. **Customer UX**: guest checkout, cart, phone-first login, tracking by reference, reorder.
5. **Operations**: supplier orders & drivers, driver app, admin dashboard with real aggregates.
6. **Growth features**: subscriptions, group/compound orders, business accounts.
7. **UI**: single hand-written stylesheet, no CDN, no web fonts, works without JavaScript.

## 5. Data preservation strategy

- Existing tables (`users`, `supplier`, `orders`, `reviews`) are kept; only **nullable** columns are added (Postgres rejects `ADD COLUMN … NOT NULL` on non-empty tables).
- Legacy order fields (`water_type`, `quantity`, `price_per_litre`, `total_price`, `preferred_delivery_time`, `is_confirmed`) are preserved and still displayed for old orders.
- Hibernate 6 creates CHECK constraints (Postgres) / native ENUM columns (MySQL) for enum columns; adding `OUT_FOR_DELIVERY`, `ADMIN`, `DRIVER` would violate them, so `LegacySchemaUpgrader` relaxes those constraints idempotently at start-up.
- Each existing supplier gets a default product generated from their legacy per-litre price so they remain orderable.
