# AquaFlow Ghana — Water Delivery Platform

A mobile-first, low-bandwidth Spring Boot water delivery platform built for Ghanaian communities (Teshie, Nungua, Ashaiman, Spintex, Sakumono, Tema and Greater Accra).

## What's Included

- **Customer Experience**
  - Browse verified water depots and live prices without creating an account.
  - Water products matching how Ghanaians buy water: sachet water bags, bottled water packs, 18.9 L dispenser refills, new dispenser bottles, and polytank/tanker fills.
  - Shopping cart and **guest checkout** with landmark-first addresses, area-based delivery fees, optional GhanaPost GPS (`GZ-183-8164`), and optional one-tap phone GPS pin.
  - **Cash on Delivery** and **Mobile Money** (MTN MoMo, Telecel Cash, AirtelTigo Money via Paystack with HMAC-SHA512 webhook verification).
  - Order tracking by reference (`AQ-XXXXXX`) with status stepper, audit timeline, rider Call/WhatsApp buttons, and customer cancellation (with automatic stock restoration).
  - Phone-first sign-in (`024 412 3456` or e-mail), saved landmark addresses, one-click reorder, verified-order-only reviews, **recurring auto-deliveries** (weekly / bi-weekly / monthly), **compound/community group orders** with split delivery fees, and **business accounts** with printable monthly statements.
- **Supplier & Rider Operations**
  - Supplier dashboard with real revenue, uncollected cash, and low-stock alerts.
  - Product catalogue and stock management, delivery area selection, promotions, and rider management.
  - Dedicated mobile-first **Rider portal** (`/driver`) with assigned stops, landmarks, GhanaPost GPS, Google Maps link, Call/WhatsApp buttons, and Cash Collected recording.
- **Admin Dashboard**
  - Real database-backed analytics (paid revenue, MoMo vs Cash mix, uncollected cash, top areas, top suppliers, low-stock alerts).
  - Supplier approvals, configurable delivery zones & fees, refund tracking, user management, SMS/notification logs, and CSV financial export.
- **Low-Bandwidth & Offline Resilience**
  - Zero external CSS/JS/font CDNs (~10 KB CSS, ~3 KB progressive JS), gzip compression, content-hashed caching, and PWA offline shell.

## Quick Start

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

See [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) for production PostgreSQL, Paystack Mobile Money, and Arkesel SMS configuration, and [docs/AUDIT.md](docs/AUDIT.md) for the pre-upgrade technical audit.
