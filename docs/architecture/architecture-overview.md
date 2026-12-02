# Architecture overview

A local-first e-commerce **testing platform**. It is deliberately small, but it behaves like a real
microservices system: isolated databases, synchronous and asynchronous communication, a saga with
compensation, and enough failure modes to be worth testing. It is **not** a production commerce
system and makes no PCI or production-security claims.

## System context

```mermaid
flowchart LR
  B[Browser] --> F[frontend<br/>nginx + React]
  F -- /api --> G[api-gateway<br/>Spring Cloud Gateway]
  T[Test tools<br/>REST Assured / Playwright] --> G
  G --> U[user-service]
  G --> P[product-service]
  G --> O[order-service]
  G --> Y[payment-service]
  O -- REST: validate products --> P
  U --> UDB[(user_db)]
  P --> PDB[(product_db)]
  O --> ODB[(order_db)]
  Y --> YDB[(payment_db)]
  P -. cache .-> R[(Redis)]
  G -. rate limit .-> R
  U == events ==> K{{Kafka KRaft}}
  P == events ==> K
  O <== events ==> K
  Y <== events ==> K
```

## Components

| Component | Responsibility | Port (host) |
|---|---|---|
| frontend | Customer shop and admin/testing console | 3000 |
| api-gateway | Routing, JWT validation, CORS, correlation ID, rate limiting | 8080 |
| user-service | Registration, login/JWT issue, profile, addresses, roles | 8081 |
| product-service | Catalogue, categories, brands, variants, prices, search | 8082 |
| order-service | Cart, checkout saga, inventory, orders | 8083 |
| payment-service | Mock payments, refunds, signed webhooks | 8084 |
| postgres | One server, four databases, four database users | 5433 |
| redis | Product cache and gateway rate-limit buckets | 6379 |
| kafka | Single-node KRaft broker | 29092 |

All published ports bind to `127.0.0.1` only.

## Technology baseline

Java 21, Spring Boot **3.5.16**, Spring Cloud **2025.0.3** (the matching release train), Maven,
PostgreSQL 16, Redis 7.4, Apache Kafka 3.9 (KRaft), React 19 + TypeScript 5.9 + Vite 7.

## Key decisions

| Decision | Reason |
|---|---|
| Exactly four business services; cart and inventory are modules of order-service | Required scope; stock reservation and order creation can share one local transaction. |
| One shared library, `platform-common`, limited to technical plumbing | Outbox, consumer de-duplication, error format and JWT handling must behave identically everywhere. It contains no business logic and no service DTOs. |
| user-service issues RS256 JWTs and serves JWKS | Resource servers can verify but never mint tokens. Pointing `JWT_JWK_SET_URI`/`JWT_ISSUER` at another OpenID Connect provider swaps the issuer. |
| Orchestrated saga in order-service, events over Kafka | One place owns order state; payment is naturally asynchronous. |
| Transactional outbox | A state change and its event commit atomically; Kafka outages delay events instead of losing them. |
| Single PostgreSQL server with per-service database **and** role | Logical isolation at laptop-friendly cost. A role cannot connect to another service's database. |

See also: [microservices design](microservices-design.md), [communication](service-communication.md),
[database design](database-design.md), [deployment](deployment-architecture.md).
