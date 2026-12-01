# Database design

One PostgreSQL 16 server hosts four databases, each owned by its own role. `CONNECT` is revoked
from `PUBLIC`, so a service's credentials cannot open another service's database. There are no
cross-database foreign keys; references such as `orders.user_id` are plain UUIDs.

Conventions: UUID primary keys, `timestamptz` in UTC, money as `numeric(12,2)` (`BigDecimal`),
`version` columns for optimistic locking. Hibernate runs with `ddl-auto=validate`; Flyway owns the
schema.

Every database also has the plumbing tables `outbox_events` and `processed_events`.

## user_db

| Table | Notes |
|---|---|
| `users` | unique `lower(email)`; password hash; `status` |
| `user_roles` | `(user_id, role)` primary key |
| `addresses` | FK users; partial unique index: one default per user |
| `user_preferences` | 1:1 with users |
| `user_audit_logs` | append-only; index `(user_id, created_at)` |
| `signing_keys` | local JWT signing key when `JWT_PRIVATE_KEY` is not supplied |

## product_db

| Table | Notes |
|---|---|
| `categories` | unique name and slug; optional parent |
| `brands` | unique name |
| `products` | FK category and brand; `status`; `min_price`; JSON specifications |
| `product_variants` | FK product; **unique `sku`** |
| `product_prices` | FK variant; partial unique index: one open price (`valid_to is null`) |
| `product_images` | FK product |

## order_db

| Table | Notes |
|---|---|
| `carts` | unique `user_id` |
| `cart_items` | FK cart; unique `(cart_id, sku)`; `quantity > 0` |
| `inventory` | primary key `sku`; `CHECK (0 <= reserved <= on_hand)` |
| `inventory_reservations` | FK order; unique `(order_id, sku)`; `RESERVED/COMMITTED/RELEASED` |
| `orders` | unique `order_number`; index `(user_id, created_at)`, `(status, created_at)` |
| `order_items` | FK order; **snapshots** of product name, SKU and unit price |
| `order_status_history` | FK order |
| `idempotency_records` | unique `(scope, owner_id, idempotency_key)` |

## payment_db

| Table | Notes |
|---|---|
| `payments` | **unique `order_id`**; `refunded_amount <= amount` |
| `payment_attempts` | FK payment; unique `(payment_id, attempt_number)` |
| `refunds` | FK payment |
| `payment_webhook_events` | unique `provider_event_id` (duplicate callback guard) |
| `idempotency_records` | unique `(scope, owner_id, idempotency_key)` |

## Initialisation and seed data

`infrastructure/postgres/init/01-create-databases.sh` creates databases and roles the first time the
data volume is created. Flyway migrations live in each service under `db/migration`. Seed data lives
under `db/seed` as repeatable, `ON CONFLICT DO NOTHING` migrations and is loaded only when
`SEED_DATA_LOCATION` includes it (the local default).

Reset everything with `docker compose down -v` (**deletes all local database data**).
