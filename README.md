# TestMart — E-commerce Microservices Testing Platform

A small online shop built as microservices, made for **practising and automating tests**: REST APIs,
service-to-service calls, Kafka events, databases, failures and recovery. It runs entirely on your
machine with free software.

> **Not a production system.** Payments are simulated, all default passwords are public, and no
> PCI or production-security compliance is claimed.

**Stack:** Java 21 · Spring Boot 3.5 · Spring Cloud Gateway · React 19 + TypeScript · PostgreSQL 16 ·
Redis 7.4 · Apache Kafka 3.9 (KRaft) · Docker Compose · Helm (AKS)

## Contents

- [Quick start](#quick-start)
- [Try it](#try-it)
- [Architecture](#architecture)
- [URLs and ports](#urls-and-ports)
- [API reference](#api-reference)
- [Events and data](#events-and-data)
- [Configuration](#configuration)
- [Development](#development)
- [Testing](#testing)
- [Deploy to AKS](#deploy-to-aks)
- [CI/CD](#cicd)
- [Troubleshooting](#troubleshooting)
- [Project status](#project-status)

---

## Quick start

### You need

| Tool | Used for |
|---|---|
| Docker Desktop (running) | The application and backend tests |
| Node.js 20 or later | Frontend, API, and browser tests only |

You do **not** need Java or Maven. Both run inside containers.

### Start

From the project folder:

```bash
docker compose up -d --build
docker compose ps
```

The first build takes several minutes. When all nine services show **healthy**, open
**http://localhost:3000**. The website starts last.

No `.env` file, API key or cloud account is required.

### Sign in

| Role | Email | Password |
|---|---|---|
| Admin | `admin@example.com` | `Admin123!` |
| Customer | `alice@example.com` | `Customer123!` |
| Customer | `bob@example.com` | `Customer123!` |
| Customer | `carol@example.com` | `Customer123!` |

Click **Sign in** at the top right, or **Register** to create a new customer account.

### Stop

| Command | Effect |
|---|---|
| `docker compose down` | Stops the application and **keeps** your data |
| `docker compose down -v` | Stops it and **permanently deletes all local database data** |

---

## Try it

1. Sign in as a customer.
2. Open a product and add it to your cart.
3. Go to checkout, enter or select an address, and pick a **Payment simulation**.
4. Watch the order status on the result page.

| Simulation | What happens | Final order status |
|---|---|---|
| Success | The payment is authorised | `CONFIRMED` |
| Failure | The payment is declined and stock is released | `CANCELLED` |
| Timeout | The gateway is tried 3 times, then the payment fails | `CANCELLED` |
| Pending | Waits for an admin decision, or expires after 15 minutes | `PENDING_PAYMENT` until resolved |
| Duplicate callback | The gateway reports success twice; it counts once | `CONFIRMED` |

To resolve a pending payment, sign in as admin and open **Admin → Payments & simulation**. There you
can approve, decline, approve twice, capture, and refund.

### Products made for testing

| Product | SKU | Use it to test |
|---|---|---|
| Sold-out Air Fryer | `HOME-SOLDOUT-001` | No stock |
| Limited Edition Console | `ELEC-LIMITED-001` | One unit: two buyers competing |
| Unreleased Earbuds | `ELEC-DRAFT-001` | A draft that only admins can see |
| Out-of-print Almanac | `BOOK-ARCHIVED-001` | An archived product that cannot be bought |

---

## Architecture

```mermaid
flowchart LR
  B[Browser] --> F[frontend<br/>React + nginx]
  F -- /api --> G[api-gateway]
  G --> U[user-service]
  G --> P[product-service]
  G --> O[order-service]
  G --> Y[payment-service]
  O -- REST: check price --> P
  U --> UDB[(user_db)]
  P --> PDB[(product_db)]
  O --> ODB[(order_db)]
  Y --> YDB[(payment_db)]
  P -. cache .-> R[(Redis)]
  G -. rate limit .-> R
  U == events ==> K{{Kafka}}
  P == events ==> K
  O <== events ==> K
  Y <== events ==> K
```

| Service | Owns |
|---|---|
| **user-service** | Registration, sign-in (issues JWTs), profiles, addresses, roles |
| **product-service** | Products, variants, SKUs, prices, categories, brands, search |
| **order-service** | Cart, checkout, inventory, orders |
| **payment-service** | Mock payments, refunds, signed webhooks |
| **api-gateway** | Routing, token check, CORS, correlation IDs, rate limiting |

### Checkout flow

order-service coordinates the saga.

```mermaid
sequenceDiagram
  actor C as Customer
  participant O as order-service
  participant P as product-service
  participant K as Kafka
  participant Y as payment-service
  C->>O: Checkout (Idempotency-Key)
  O->>P: Check products and prices
  O->>O: Reserve stock, create order (PENDING_PAYMENT)
  O-->>C: 201 Created
  O->>K: OrderCreated
  K->>Y: OrderCreated
  Y->>Y: Call the mock gateway
  Y->>K: PaymentAuthorized or PaymentFailed
  K->>O: Payment result
  alt Authorised
    O->>O: Commit stock, CONFIRMED
    O->>K: OrderConfirmed
  else Failed
    O->>O: Release stock, CANCELLED
    O->>K: OrderCancelled
  end
```

How it stays reliable:

- **No overselling:** stock is reserved with a single conditional database update.
- **Safe retries:** checkout, manual payments and refunds use an `Idempotency-Key`.
- **No lost events:** events are saved with the data change (transactional outbox), then sent to Kafka.
- **No double processing:** consumers record or check what they have already handled.
- **Failed messages:** after retries they go to `<topic>.DLT`.

More detail: [architecture overview](docs/architecture/architecture-overview.md) ·
[service design](docs/architecture/microservices-design.md) ·
[communication and failure handling](docs/architecture/service-communication.md)

---

## URLs and ports

All ports accept connections from this computer only (`127.0.0.1`).

| What | Address |
|---|---|
| Website | http://localhost:3000 |
| API gateway | http://localhost:8080/api/v1 |
| Swagger UI: users | http://localhost:8081/swagger-ui/index.html |
| Swagger UI: products | http://localhost:8082/swagger-ui/index.html |
| Swagger UI: orders | http://localhost:8083/swagger-ui/index.html |
| Swagger UI: payments | http://localhost:8084/swagger-ui/index.html |
| Health (any service) | `http://localhost:<port>/actuator/health` |
| PostgreSQL | `localhost:5433` (not 5432, to avoid a locally installed PostgreSQL) |
| Redis | `localhost:6379` |
| Kafka | `localhost:29092` |

---

## API reference

Call APIs through the gateway. Send `Authorization: Bearer <token>` unless the access is **Public**.
Swagger UI is useful for browsing contracts, but it has no field for a token, so use a client such as
PowerShell, curl or Postman for protected calls.

**PowerShell example**

```powershell
$login = Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/auth/login `
  -ContentType 'application/json' `
  -Body (@{ email = 'alice@example.com'; password = 'Customer123!' } | ConvertTo-Json)

$auth = @{ Authorization = "Bearer $($login.accessToken)" }
Invoke-RestMethod -Uri http://localhost:8080/api/v1/orders -Headers $auth
```

### Users

| Method | Path (under `/api/v1`) | Access |
|---|---|---|
| POST | `/users` — register | Public |
| POST | `/auth/login` | Public |
| GET, PUT | `/users/me` | Signed in |
| GET, PUT | `/users/me/preferences` | Signed in |
| GET, POST | `/users/me/addresses` | Signed in |
| PUT, DELETE | `/users/me/addresses/{id}` | Owner |
| GET | `/users/{id}` | Owner or admin |
| GET | `/users` — search by `email`, `status` | Admin |
| PATCH | `/users/{id}/status` | Admin |
| PUT | `/users/{id}/roles` | Admin |
| GET | `/users/{id}/audit-logs` | Admin |

### Catalogue

| Method | Path | Access |
|---|---|---|
| GET | `/products`, `/products/search?q=` | Public (admins can also filter by `status`) |
| GET | `/products/{id}`, `/products/sku/{sku}` | Public (drafts are hidden) |
| POST | `/products` | Admin |
| PUT, DELETE | `/products/{id}` — delete archives | Admin |
| PATCH | `/products/{id}/publish` | Admin |
| GET | `/categories`, `/brands` | Public |
| POST | `/categories`, `/brands` | Admin |
| PUT, DELETE | `/categories/{id}`, `/brands/{id}` | Admin |

List parameters: `q`, `category`, `brand` (slugs), `minPrice`, `maxPrice`, `page`, `size` (1–100),
and `sort` (`name`, `price` or `createdAt`, with `,asc` or `,desc`).

### Cart, checkout, orders and inventory

| Method | Path | Access |
|---|---|---|
| GET, DELETE | `/cart` | Signed in |
| POST | `/cart/items` — `{ "sku", "quantity" }` | Signed in |
| PUT, DELETE | `/cart/items/{id}` | Signed in |
| POST | `/checkout` — needs `Idempotency-Key` | Signed in |
| GET | `/orders` (`all=true` is admin only) | Signed in |
| GET | `/orders/{id}` | Owner or admin |
| POST | `/orders/{id}/cancel` | Owner or admin |
| PATCH | `/orders/{id}/status` — `PROCESSING`, `SHIPPED`, `DELIVERED` | Admin |
| GET | `/orders/stats` | Admin |
| GET | `/inventory/{sku}` | Public |
| GET, POST | `/inventory` | Admin |
| PUT | `/inventory/{sku}` | Admin |

Checkout body:

```json
{
  "shippingAddress": {
    "recipient": "Alice Anderson", "line1": "1 Test Street", "city": "Springfield",
    "postalCode": "62701", "country": "US"
  },
  "paymentSimulation": "SUCCESS"
}
```

A new order returns `201`. Repeating the same key and body returns `200` with the same order.
Reusing a key with a different body returns `422`.

### Payments

| Method | Path | Access |
|---|---|---|
| GET | `/payments` (`orderId`, `status`; `all=true` is admin only) | Signed in |
| POST | `/payments` — manual testing; needs `Idempotency-Key` | Admin |
| GET | `/payments/{id}`, `/payments/{id}/refunds` | Owner or admin |
| GET | `/payments/{id}/attempts` | Admin |
| POST | `/payments/{id}/capture` | Admin |
| POST | `/payments/{id}/refunds` — needs `Idempotency-Key` | Admin |
| POST | `/payments/{id}/simulate-callback` | Admin |
| POST | `/payments/webhooks/mock` | Signed webhook |

The webhook needs the header `X-Mock-Signature: t=<unix seconds>,v1=<hex>`, where `<hex>` is the
HMAC-SHA256 of `<t>.<raw body>` using `PAYMENT_WEBHOOK_SECRET`. The body is
`{ "eventId", "type", "paymentId", "reason" }`, with type `payment.authorized` or `payment.failed`.

### Errors

Application errors share one shape. A rate-limited request (`429`) has an empty body.

```json
{
  "timestamp": "2026-01-15T10:30:00Z",
  "status": 409,
  "code": "INSUFFICIENT_STOCK",
  "message": "There is not enough stock for one or more items",
  "path": "/api/v1/checkout",
  "correlationId": "0d6f6a1e-8a5e-4a0e-9d3b-7a0b6f7f9c11",
  "details": [ { "field": "HOME-LAMP-001", "message": "requested 5, available 2" } ]
}
```

Send your own UUID in `X-Correlation-Id` to follow one request through the service logs.

---

## Events and data

| Topic | Events |
|---|---|
| `user.events` | `UserRegistered` |
| `product.events` | `ProductCreated`, `ProductUpdated` |
| `order.events` | `OrderCreated`, `OrderConfirmed`, `OrderCancelled` |
| `payment.events` | `PaymentAuthorized`, `PaymentFailed`, `RefundCompleted` |

Payloads and the retry policy: [event contracts](docs/events.md).

Each service has its own database (`user_db`, `product_db`, `order_db`, `payment_db`) and database
user. Flyway manages the tables and loads sample data: 4 accounts, 6 categories, 27 products and
3 sample orders with payments. See [database design](docs/architecture/database-design.md).

Open a database shell:

```bash
docker compose exec postgres psql -U postgres -d order_db
```

---

## Configuration

To change a setting, copy [.env.example](.env.example) to `.env`, edit it, then run
`docker compose up -d`.

| Setting | Default | Meaning |
|---|---|---|
| `FRONTEND_PORT`, `GATEWAY_PORT` | 3000, 8080 | Ports on your computer |
| `ORDER_PAYMENT_TIMEOUT` | `PT15M` | When unpaid orders are cancelled |
| `PAYMENT_SIMULATION_ENABLED` | `true` | Allows choosing non-success outcomes |
| `GATEWAY_RATE`, `GATEWAY_BURST` | 50, 100 | General rate limit |
| `GATEWAY_LOGIN_RATE`, `GATEWAY_LOGIN_BURST` | 5, 20 | Sign-in rate limit |
| `SEED_DATA_LOCATION` | `classpath:db/seed` | Sample data |

Notes:

- Database passwords and sample data are set up when the database is **first created**. Changing a
  password later does not update existing accounts.
- To start empty, set `SEED_DATA_LOCATION=classpath:db/noseed` before creating a new database.
  There is then **no admin account**, and the API cannot create the first one.
- Never commit a `.env` file containing real credentials.

### Optional tools (not yet tested)

These are configured but have never been started.

| Tool | Command | Address |
|---|---|---|
| Prometheus, Loki, Tempo | `docker compose --profile monitoring up -d` | Prometheus http://localhost:9090 |
| Keycloak | `docker compose --profile keycloak up -d` | http://localhost:8180 |

- **Traces:** also set `TRACING_EXPORT_ENABLED=true`.
- **Dashboards:** no dashboard tool is included at the moment, so Loki and Tempo can only be
  queried through their APIs.
- **Logs:** log collection expects the Compose project name `ecommerce`.
- **Keycloak as the token issuer:** set `JWT_ISSUER=http://localhost:8180/realms/ecommerce`,
  `JWT_JWK_SET_URI=http://keycloak:8080/realms/ecommerce/protocol/openid-connect/certs`,
  `JWT_LOCAL_ISSUER=false` and `USER_JIT_PROVISIONING=true`. This is for API testing only: the
  website sign-in does not work in this mode.

---

## Development

After changing one component, rebuild only that one:

```bash
docker compose up -d --build order-service
```

For frontend work with live reload (needs the gateway running):

```bash
cd frontend
npm ci
npm run dev        # http://localhost:5173
```

Set `VITE_DEV_PROXY_TARGET` if the gateway is not at `http://localhost:8080`.

### Project layout

```text
├── api-gateway/              Spring Cloud Gateway
├── backend/
│   ├── platform-common/      Shared plumbing: errors, security, events, outbox
│   ├── user-service/
│   ├── product-service/
│   ├── order-service/
│   └── payment-service/
├── frontend/                 React + TypeScript
├── tests/
│   ├── system/               API tests against the running app
│   ├── e2e/                  Playwright browser tests
│   └── performance/          k6 load tests
├── infrastructure/           PostgreSQL, Keycloak and monitoring settings
├── deploy/
│   ├── helm/ecommerce/       Helm chart (AKS and local clusters)
│   └── kind/                 Local test cluster settings
├── .github/workflows/        CI/CD
├── scripts/                  Maven, k6, image build and secret helpers
├── docs/                     Design documents
├── docker-compose.yml
└── pom.xml                   Parent Maven build
```

---

## Testing

| Level | Tools | App must be running? |
|---|---|---|
| Backend unit | JUnit 5, Mockito, AssertJ | No |
| Backend integration and API | Testcontainers, REST Assured | No (needs Docker) |
| Frontend | Vitest, Testing Library | No |
| System API | Node test runner | Yes |
| Browser | Playwright | Yes |
| Load | k6 | Yes |

### Backend

Windows PowerShell:

```powershell
.\scripts\mvn.ps1 -B verify                                  # all modules
.\scripts\mvn.ps1 -B verify -pl backend/order-service -am    # one service
```

Git Bash, macOS or Linux:

```bash
./scripts/mvn.sh -B verify
```

If PowerShell blocks the script, run
`powershell -ExecutionPolicy Bypass -File .\scripts\mvn.ps1 -B verify`.
Reports are written to each module's `target/surefire-reports` and `target/failsafe-reports`.

Optional profiles: `-Pstatic-analysis` (SpotBugs) and `-Pcoverage` (JaCoCo reports in each
module's `target/site/jacoco`). Coverage is off by default because on Windows, writing its data
through the container's shared folder is slow enough to hang test shutdown.

### Frontend

```bash
cd frontend
npm ci
npm run lint
npm run typecheck
npm test
```

### System API tests

These **add test data** to your local databases.

```bash
cd tests/system
npm run smoke         # successful and failed purchases
npm run negative      # errors, duplicates and security
npm run resilience    # DISRUPTIVE, see below
```

`resilience` stops and restarts this project's containers, including the databases and Kafka, and
recreates them all once. It keeps your data volumes. Run it only on your own local setup.

If you changed ports or passwords, set `API_URL` or `SEED_ADMIN_PASSWORD` first.

All three also run against Kubernetes. Point `API_URL` at the gateway and set **both**
`K8S_CONTEXT` and `K8S_NAMESPACE`; every `kubectl` call then names that cluster. See
[AKS deployment](docs/aks-deployment.md#check-the-deployment).

### Browser tests

```bash
cd tests/e2e
npm install
npx playwright install chromium
npm test
npm run report
```

These cover registration, purchase, failed payment and stock release, profile and addresses, the
admin console, and a mobile layout. They also add test data.

### Load tests

```powershell
.\scripts\run-k6.ps1 product-listing
.\scripts\run-k6.ps1 checkout -Vus 10 -Duration 1m
```

Scripts: `product-listing`, `product-details`, `login`, `cart`, `checkout`, `order-retrieval`.
On Bash use `VUS=10 DURATION=1m ./scripts/run-k6.sh checkout`.

Before load testing, raise the rate limits:

```bash
docker compose -f docker-compose.yml -f tests/performance/docker-compose.perf.yml up -d
```

Restore them afterwards with `docker compose up -d`.

### Where each failure scenario is tested

| Scenario | Tests |
|---|---|
| Product unavailable, insufficient stock | order integration, system `negative` |
| Overselling, duplicate checkout | order integration, system `negative` |
| Payment failure and timeout | payment integration, system `negative` |
| Duplicate events and callbacks | order and payment integration, system `negative` |
| Retry and dead-letter topic | order integration |
| Invalid token, unauthorised admin access | service and gateway integration, system `negative` |
| Kafka down, database down, service restart | system `resilience` |

---

## Deploy to AKS

A Helm chart installs everything into an existing AKS cluster, with **PostgreSQL, Kafka and Redis
inside the cluster** and **no Ingress**. The website is exposed by a `LoadBalancer` Service, which
is **internal** in the supplied AKS settings.

```powershell
# 1. Build and push the images (after: az acr login --name <registry>)
.\scriptsuild-push-images.ps1 -Registry <registry>.azurecr.io -Tag 1.0.0

# 2. Create the namespace and random passwords
kubectl --context <context> create namespace shop
.\scripts\create-k8s-secret.ps1 -Context <context> -Namespace shop

# 3. Install
helm upgrade --install ecommerce deploy/helm/ecommerce --kube-context <context> -n shop `
  -f deploy/helm/ecommerce/values-aks.yaml --set image.registry=<registry>.azurecr.io `
  --wait --timeout 15m
```

Read the full guide first: **[docs/aks-deployment.md](docs/aks-deployment.md)**. It covers
registry access, passwords, settings, deployment tools that need plain YAML, backups, security and
troubleshooting.

## CI/CD

Six GitHub Actions workflows build and test changed components, scan for secrets and run a Compose
smoke test. They push no images and deploy nothing. See [docs/ci-cd.md](docs/ci-cd.md).

---

## Troubleshooting

Start with:

```bash
docker compose ps
docker compose logs -f order-service    # replace with the service name
```

| Problem | What to do |
|---|---|
| The website does not load | Wait until all services are healthy. Use `http://`, not `https://`. Try http://127.0.0.1:3000, because the ports accept IPv4 only |
| `401 Unauthorized` at port 8080 | Expected: the gateway is an API, not a website. Open port 3000 |
| Cannot open it from another device | Expected: ports accept connections from this computer only |
| "Port is already allocated" | Change that port in `.env` |
| A service stays unhealthy or restarts | Read its logs. Check that Docker has enough memory; each Java service may use up to 768 MB |
| "Password authentication failed" for a database | The database was created with other passwords. Restore them. `docker compose down -v` also fixes it, but **deletes all data** |
| "Email or password is incorrect" | Passwords are case-sensitive. Seed passwords apply only when the data is first created |
| "Too many requests" (`429`) | Wait a few seconds, or raise the rate limits in `.env` |
| An order stays `PENDING_PAYMENT` | Check the Kafka and payment-service logs. A **Pending** simulation waits by design. Unpaid orders expire after 15 minutes |
| A new product shows no stock | New SKUs start at zero. Set the quantity in **Admin → Inventory** |
| Backend tests cannot start containers | Make sure Docker Desktop is running |

Inspect failed messages:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic payment.events.DLT \
  --from-beginning --timeout-ms 10000
```

---

## Project status

Results from development runs on Windows with Docker Desktop. Run the tests again for current results.

| Area | Result |
|---|---|
| platform-common tests | 13 of 13 passed |
| user-service tests | 27 of 27 passed |
| product-service tests | 14 of 14 passed |
| order-service unit tests | 18 of 18 passed |
| order-service integration tests | **16 of 18 passed.** The 2 failures were a test-client error; the fix has not been re-run |
| payment-service tests | 39 of 39 passed |
| api-gateway tests | 7 of 7 passed |
| Frontend lint, type check, build, tests | Passed (13 of 13 tests) |
| Running stack | All 9 containers healthy |
| System `smoke` test | 4 of 4 passed |
| System `negative` and `resilience` tests | **Not run** |
| Playwright tests (12) | **Not run** |
| k6 scripts (6) | **Not run** |
| Data surviving a restart | **Not verified** |
| Monitoring, Keycloak, SonarQube | **Not tested** |
| Security scans (Trivy, Gitleaks) | **Not run** |
| CI/CD and Kubernetes | **Not built yet** (postponed until the local run is settled) |

Some backend test processes were force-closed after a slow shutdown. The cause is not yet known.

### Known limitations

- USD only.
- Suspending a user blocks new sign-ins, but an existing token works until it expires (1 hour by default).
- Event ordering assumes one running instance of each service.
- Mock callbacks that are waiting to be sent are lost if payment-service restarts. The order then expires.
- If Redis fails while a product is updated, an old price may be cached for up to 5 minutes.
- Anyone calling the gateway directly can fake the client address used for anonymous rate limits.
- The website keeps the token in browser session storage, which page scripts can read.
- `UserRegistered` and `OrderConfirmed` have no consumer inside the platform.

More: [implementation roadmap](docs/implementation-roadmap.md) ·
[deployment architecture](docs/architecture/deployment-architecture.md)
