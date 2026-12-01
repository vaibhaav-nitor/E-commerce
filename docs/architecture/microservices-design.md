# Microservices design

## Internal layering

Every service uses the same package layout. Dependencies point downwards only.

```
api/          REST controllers and request/response records (DTOs)
service/      use cases and transaction boundaries
domain/       JPA entities, enums, state machines
repository/   Spring Data repositories
messaging/    Kafka consumers (producers go through the outbox)
config/       Spring configuration
```

JPA entities are never serialised to clients.

## platform-common (technical only)

Auto-configured: error model and exception handler, correlation-ID filter, JWT resource-server
security, event envelope, transactional outbox, processed-event store, Kafka retry/dead-letter
handler, paging response.

## user-service

- Registration (BCrypt), login, JWT issue, JWKS endpoint.
- Profile, preferences, addresses (one default per user), account status, roles, admin lookup.
- Roles: `CUSTOMER`, `ADMIN`. Permissions derive from roles.
- Account status: `ACTIVE`, `SUSPENDED`, `DEACTIVATED`. Non-active accounts cannot log in. Tokens
  already issued stay valid until they expire (stateless JWT).
- Writes `user_audit_logs` for security-relevant changes.

## product-service

- Categories, brands, products, variants (each with a unique SKU), price history, image metadata.
- Product status: `DRAFT` -> `PUBLISHED` -> `ARCHIVED`. Only published products are visible to
  non-admins. `DELETE` archives (soft delete) so order history stays meaningful.
- `products.min_price` is maintained by the service so listing can filter and sort by price.
- Redis caches single-product reads; entries are evicted after commit. A Redis failure is logged
  and the read falls through to PostgreSQL.

## order-service

Internal modules: `cart`, `inventory`, `checkout`, `order`.

### Inventory model

`available = quantity_on_hand - quantity_reserved`

| Step | Effect |
|---|---|
| Reserve (checkout) | `reserved += q`, only if `available >= q`, in one conditional `UPDATE` |
| Commit (payment authorised) | `on_hand -= q`, `reserved -= q` |
| Release (failed / expired / cancelled before payment) | `reserved -= q` |
| Restock (cancelled after confirmation) | `on_hand += q` |

The conditional `UPDATE` takes a row lock, so concurrent checkouts cannot oversell. SKUs are
reserved in sorted order to avoid deadlocks. `CHECK` constraints are the last line of defence.

### Order state machine

```mermaid
stateDiagram-v2
  [*] --> CREATED
  CREATED --> PENDING_PAYMENT
  PENDING_PAYMENT --> CONFIRMED: PaymentAuthorized
  PENDING_PAYMENT --> CANCELLED: PaymentFailed / timeout / customer
  CONFIRMED --> PROCESSING: admin
  CONFIRMED --> CANCELLED: customer or admin
  PROCESSING --> SHIPPED: admin
  PROCESSING --> CANCELLED: admin
  SHIPPED --> DELIVERED: admin
```

Refunds are not an order status; they belong to payment-service.

## payment-service

- One payment per order (unique constraint) - the primary duplicate-payment guard.
- `PaymentGatewayAdapter` interface with `MockPaymentGatewayAdapter` as the only implementation.
- Statuses: `INITIATED`, `PENDING`, `AUTHORIZED`, `CAPTURED`, `FAILED`, `VOIDED`,
  `PARTIALLY_REFUNDED`, `REFUNDED`.

| Simulation | Behaviour |
|---|---|
| `SUCCESS` | Authorised immediately |
| `FAILURE` | Declined; `PaymentFailed` |
| `TIMEOUT` | Gateway call times out; retried up to 3 attempts, then `FAILED` with `GATEWAY_TIMEOUT` |
| `PENDING` | Stays `PENDING` until a signed webhook arrives (or the order expires) |
| `DUPLICATE_CALLBACK` | `PENDING`, then the same signed callback is delivered twice |
| Refund `SUCCESS` / `FAILURE` | Refund `COMPLETED` / `FAILED` |

No card numbers, CVVs or bank details are accepted or stored. This is not a PCI-compliant system.

## api-gateway

Routing, JWT validation, CORS, `X-Correlation-Id`, Redis token-bucket rate limiting, JSON errors,
health. No business logic. Every backend service **also** validates the JWT and enforces its own
authorisation.
