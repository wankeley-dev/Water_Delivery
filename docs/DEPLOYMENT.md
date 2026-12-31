# Deployment & Configuration Guide — AquaFlow Ghana

## 1. Running Locally

### Quick start (no database setup required)
Starts with an embedded H2 database (`./data/aquaflow-dev`) and clearly labelled demo accounts/depots:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Demo accounts (only created in the `dev` profile on an empty database):
- **Admin:** `admin@aquaflow.local` / `Admin123456!`
- **Customer:** `0244123456` (or `customer@aquaflow.local`) / `Customer123!`
- **Supplier (Teshie):** `0541112233` (or `teshie@aquaflow.local`) / `Supplier123!`
- **Delivery Rider:** `0552223344` / `Rider1234!`
- **Supplier (Ashaiman):** `0203334455` (or `ashaiman@aquaflow.local`) / `Supplier123!`

### Local MySQL (existing `waterapp` database)
```bash
MYSQL_PASSWORD=your_password ./mvnw spring-boot:run
```
Existing tables (`users`, `supplier`, `orders`, `reviews`) and records are preserved. New columns are nullable and `LegacySchemaUpgrader` relaxes v1 enum constraints automatically on startup.

---

## 2. Production Deployment (Railway / Docker / PostgreSQL)

Set `SPRING_PROFILES_ACTIVE=postgres` and provide the following environment variables. **Never commit real secrets to Git.**

| Variable | Required | Description |
|----------|----------|-------------|
| `SPRING_PROFILES_ACTIVE` | Yes | Set to `postgres` in production. |
| `PGHOST`, `PGPORT`, `PGDATABASE`, `PGUSER`, `PGPASSWORD` | Yes | PostgreSQL connection details (Railway sets these automatically). |
| `PUBLIC_BASE_URL` | Yes | Public HTTPS URL, e.g. `https://aquaflow.com.gh` (used for Paystack callbacks & SMS tracking links). |
| `REMEMBER_ME_KEY` | Yes | Random 32+ char secret so "Keep me signed in" survives restarts. |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_PHONE` | First boot | Creates the first Administrator account if no admin exists (`ADMIN_PASSWORD` must be ≥ 12 chars). |
| `UPLOADS_DIR` | Recommended | Persistent volume path for supplier photos (e.g. `/data/uploads`). |
| `SUPPLIER_REQUIRE_APPROVAL` | Optional | Default `true`. New suppliers must be approved in `/admin/suppliers` before going online. |
| `SEED_DEMO_DATA` | Optional | Default `true`. Seeds 5 Greater Accra suppliers, 16 water products, and 2 riders idempotently on startup. Set `false` once you only want live supplier registrations. |
| `SESSION_COOKIE_SECURE` | Optional | Default `true` in `postgres` profile (requires HTTPS). |

---

## 3. External Services (Optional — Gracefully Disabled When Unset)

### Mobile Money (MTN MoMo, Telecel Cash, AirtelTigo Money) via Paystack
1. Create a Ghana merchant account at https://paystack.com.
2. Set environment variables:
   - `PAYSTACK_SECRET_KEY=sk_live_...` (or `sk_test_...` for testing)
   - `PAYSTACK_FALLBACK_EMAIL_DOMAIN=receipts.yourdomain.com.gh` (used when phone-only customers pay via MoMo)
3. In Paystack Dashboard → Settings → API Keys & Webhooks:
   - Set **Webhook URL** to `https://yourdomain.com.gh/payments/paystack/webhook`
   - Webhook signatures are verified with HMAC-SHA512 (`x-paystack-signature`).
4. If `PAYSTACK_SECRET_KEY` is left blank, Mobile Money is hidden and customers pay Cash on Delivery.

### SMS Notifications via Arkesel (Ghana)
1. Create an account at https://arkesel.com and register a Sender ID (≤ 11 chars, e.g. `AquaFlow`).
2. Set environment variables:
   - `SMS_PROVIDER=arkesel`
   - `ARKESEL_API_KEY=your_api_key`
   - `SMS_SENDER_ID=AquaFlow`
3. If unset, notifications are still delivered in-app and logged under `/admin/notifications`.

---

## 4. Health Check
- `GET /actuator/health` returns `{"status":"UP"}` without exposing internal details.
