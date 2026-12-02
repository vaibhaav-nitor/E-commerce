# Implementation roadmap and checklist

Legend: `[x]` written **and** verified, `[~]` written, not (fully) verified, `[ ]` not built.
Test results are listed under "Project status" in the [README](../README.md#project-status).

## Phase 1 - Foundation

- [x] Monorepo layout, parent POM, platform-common
- [x] Four service applications, gateway, React app

## Phase 2 - Infrastructure

- [x] PostgreSQL initialisation, Redis, Kafka (KRaft)
- [x] docker-compose.yml, core stack runs without a `.env` file
- [~] `.env.example` overrides

## Phase 3 - Backend

- [x] user-service
- [x] product-service
- [~] order-service (2 corrected integration tests need a re-run)
- [x] payment-service
- [x] Migrations, seed data, events

## Phase 4 - Business integration

- [x] Sign-in, catalogue, checkout with successful and failed payment on the running stack
- [~] Other journeys on the running stack (covered per service, not yet end to end)

## Phase 5 - Frontend

- [~] Customer portal (builds and has component tests; not verified in a browser)
- [~] Admin/testing console (not verified in a browser)

## Phase 6 - Testing

- [~] Unit, integration, REST Assured API and Kafka tests
- [x] System smoke test
- [~] System negative and resilience tests (not run)
- [~] Playwright browser tests (not run)

## Phase 7 - Dockerization

- [x] Images build and all core containers are healthy
- [x] Checkout through the gateway (smoke test)
- [~] Data persistence across restarts (not verified)

## Phase 8 - CI/CD and Kubernetes

- [~] GitHub Actions workflows (pass `actionlint`; not run on GitHub)
- [~] Helm chart for AKS and local clusters (lints and validates; see the README for test status)

## Not included, by request

Trivy, SonarQube, Grafana, the monitoring services (Prometheus, Loki, Alloy, Tempo), Keycloak,
k6 load tests, Gitleaks and SpotBugs. Ingress is also left out of the Kubernetes chart.
