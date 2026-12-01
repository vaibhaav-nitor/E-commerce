# Event contracts

## Envelope (version 1.0)

Every message is UTF-8 JSON. The record key is the aggregate id.

```json
{
  "eventId": "5b0f7c4e-4a43-4a86-9c0a-1f9f3c1f2a10",
  "eventType": "OrderCreated",
  "eventVersion": "1.0",
  "source": "order-service",
  "timestamp": "2026-01-15T10:30:00.123Z",
  "correlationId": "0d6f6a1e-8a5e-4a0e-9d3b-7a0b6f7f9c11",
  "payload": {}
}
```

Rules:

- `eventId` is unique per event. Consumers use it for de-duplication.
- `correlationId` follows the request that caused the event, across services.
- Consumers ignore unknown fields. Adding a field is a minor version change.
- Consumers reject any major version other than 1 (the message goes to the dead-letter topic).
- Delivery is **at least once**. Every consumer must tolerate duplicates.

## Events

| Event | Topic (key) | Producer | Consumers |
|---|---|---|---|
| `UserRegistered` | `user.events` (userId) | user-service | none yet |
| `ProductCreated` | `product.events` (productId) | product-service | order-service |
| `ProductUpdated` | `product.events` (productId) | product-service | order-service |
| `OrderCreated` | `order.events` (orderId) | order-service | payment-service |
| `OrderConfirmed` | `order.events` (orderId) | order-service | none yet |
| `OrderCancelled` | `order.events` (orderId) | order-service | payment-service |
| `PaymentAuthorized` | `payment.events` (orderId) | payment-service | order-service |
| `PaymentFailed` | `payment.events` (orderId) | payment-service | order-service |
| `RefundCompleted` | `payment.events` (orderId) | payment-service | none (ignored by order-service) |

"none yet" events are published for external test consumers; no service depends on them.

## Payloads

Money is a JSON number with two decimal places. Identifiers are UUID strings.

### UserRegistered
```json
{ "userId": "uuid", "email": "a@example.com", "firstName": "A", "lastName": "B" }
```

### ProductCreated / ProductUpdated
`status` is `DRAFT`, `PUBLISHED` or `ARCHIVED`. Publishing and archiving emit `ProductUpdated`.
```json
{ "productId": "uuid", "name": "Lamp", "status": "PUBLISHED",
  "variants": [ { "sku": "HOME-LAMP-001", "name": "Standard", "price": 29.99, "currency": "USD", "active": true } ] }
```

### OrderCreated
`paymentSimulation` is a test control for the mock gateway: `SUCCESS`, `FAILURE`, `TIMEOUT`,
`PENDING` or `DUPLICATE_CALLBACK`.
```json
{ "orderId": "uuid", "orderNumber": "ORD-20260115-1A2B3C4D", "userId": "uuid", "amount": 59.98,
  "currency": "USD", "items": [ { "sku": "HOME-LAMP-001", "quantity": 2, "unitPrice": 29.99 } ],
  "paymentSimulation": "SUCCESS" }
```

### OrderConfirmed
```json
{ "orderId": "uuid", "orderNumber": "ORD-...", "userId": "uuid", "amount": 59.98, "currency": "USD" }
```

### OrderCancelled
```json
{ "orderId": "uuid", "orderNumber": "ORD-...", "userId": "uuid", "amount": 59.98, "currency": "USD",
  "reason": "PAYMENT_DECLINED", "previousStatus": "PENDING_PAYMENT" }
```

### PaymentAuthorized
order-service rejects the event (dead-letter) if `amount` differs from the order total.
```json
{ "paymentId": "uuid", "orderId": "uuid", "userId": "uuid", "amount": 59.98, "currency": "USD",
  "gatewayReference": "mock_..." }
```

### PaymentFailed
`reason` is for example `PAYMENT_DECLINED` or `GATEWAY_TIMEOUT`.
```json
{ "paymentId": "uuid", "orderId": "uuid", "userId": "uuid", "amount": 59.98, "currency": "USD",
  "reason": "PAYMENT_DECLINED" }
```

### RefundCompleted
```json
{ "refundId": "uuid", "paymentId": "uuid", "orderId": "uuid", "amount": 10.00, "currency": "USD" }
```

## Retry and dead-letter policy

| Failure | Behaviour |
|---|---|
| Message is not a valid envelope or payload | Straight to `<topic>.DLT`, no retry |
| Database unavailable | Retried every 2 s until it recovers; the partition waits, nothing is lost |
| Any other processing error | 3 retries with exponential backoff (0.5 s, 1 s, 2 s), then `<topic>.DLT` |

Inspect a dead-letter topic:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic payment.events.DLT --from-beginning \
  --timeout-ms 10000 --property print.headers=true
```

The headers record the original topic, offset and exception.
