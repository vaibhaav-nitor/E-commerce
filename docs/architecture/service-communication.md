# Service communication

## Synchronous (REST)

Only one service-to-service REST call exists: **order-service -> product-service**
(`GET /api/v1/products/sku/{sku}`) for cart add and checkout price validation. It has a 2 s connect
timeout, a 3 s read timeout and one retry for connection errors and 5xx. If it still fails the
caller receives `503 PRODUCT_SERVICE_UNAVAILABLE`. It is never made inside a database transaction.

All other calls enter through the gateway.

| Gateway path | Service |
|---|---|
| `/api/v1/auth/**`, `/api/v1/users/**` | user-service |
| `/api/v1/products/**`, `/api/v1/categories/**`, `/api/v1/brands/**` | product-service |
| `/api/v1/cart/**`, `/api/v1/checkout/**`, `/api/v1/orders/**`, `/api/v1/inventory/**` | order-service |
| `/api/v1/payments/**` | payment-service |

## Asynchronous (Kafka)

Event contracts are in [../events.md](../events.md).

| Topic | Producer | Consumers | Key |
|---|---|---|---|
| `user.events` | user-service | none (available to test consumers) | userId |
| `product.events` | product-service | order-service (creates zero-stock inventory rows) | productId |
| `order.events` | order-service | payment-service | orderId |
| `payment.events` | payment-service | order-service | orderId |

Keying by `orderId` keeps all events of one order in one partition, so payment-service always sees
`OrderCreated` before `OrderCancelled`.

### Reliability

- **Outbox:** producers write to `outbox_events` in the business transaction. A scheduled relay
  claims a batch (short transaction), sends outside any transaction, then marks rows published.
  Delivery is at-least-once and ordered for a single relay instance.
- **Idempotent consumers:** `processed_events (event_id, consumer_group)` is written in the same
  transaction as the state change. State machines also ignore events that no longer apply.
- **Retry and DLT:** failed records are retried with exponential backoff, then published to
  `<topic>.DLT`. Malformed events go to the DLT without retry.

## Checkout saga (orchestrated by order-service)

```mermaid
sequenceDiagram
  autonumber
  actor C as Customer
  participant O as order-service
  participant P as product-service
  participant K as Kafka
  participant Y as payment-service
  participant M as MockPaymentGatewayAdapter
  C->>O: POST /checkout (Idempotency-Key)
  O->>O: tx: claim idempotency key
  O->>P: GET /products/sku/{sku} (no transaction open)
  P-->>O: price, status
  O->>O: tx: lock cart, reserve stock, create order PENDING_PAYMENT,<br/>write OrderCreated to outbox, clear cart, complete key
  O-->>C: 201 order PENDING_PAYMENT
  O->>K: OrderCreated
  K->>Y: OrderCreated
  Y->>Y: tx: create payment INITIATED (unique orderId)
  Y->>M: authorize (no transaction open)
  M-->>Y: result
  Y->>Y: tx: update payment, record attempt, outbox, processed event
  alt authorised
    Y->>K: PaymentAuthorized
    K->>O: PaymentAuthorized
    O->>O: tx: commit stock, CONFIRMED, outbox
    O->>K: OrderConfirmed
  else declined or timed out
    Y->>K: PaymentFailed
    K->>O: PaymentFailed
    O->>O: tx: release stock, CANCELLED, outbox
    O->>K: OrderCancelled
  end
  C->>O: GET /orders/{id}
```

### Failure and compensation

| Failure | Handling |
|---|---|
| Duplicate checkout request | Same key and body returns the original order; different body is `422`; in progress is `409` |
| Service restarts mid-saga | Uncommitted Kafka records are redelivered; outbox rows survive; payment resumes from `INITIATED` |
| Kafka unavailable | Checkout still succeeds; events wait in the outbox |
| Payment never resolves | order-service expires `PENDING_PAYMENT` orders, releases stock and emits `OrderCancelled` |
| Late authorisation of a cancelled order | Ignored by order-service; payment-service voids the payment on `OrderCancelled` |
| Cancel after capture | payment-service refunds the remaining amount and emits `RefundCompleted` |
