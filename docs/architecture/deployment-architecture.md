# Deployment architecture

## Docker Compose (primary runtime)

| Profile | Services |
|---|---|
| (default) | postgres, redis, kafka, user/product/order/payment-service, api-gateway, frontend |
| `keycloak` | Keycloak with an imported local realm |
| `monitoring` | Prometheus, Grafana, Loki, Alloy (log shipper), Tempo |
| `quality` | SonarQube Community Build |

- Containers address each other by Compose service name, never `localhost`.
- Published ports bind to `127.0.0.1`.
- Application images are multi-stage, run as non-root, contain a JRE (or nginx) only, and have
  health checks. Configuration and secrets come from environment variables (`.env`).
- Start order uses `depends_on: condition: service_healthy`.
- Monitoring is never a dependency of the core stack.

```mermaid
flowchart TB
  subgraph compose network
    frontend --> api-gateway
    api-gateway --> user-service & product-service & order-service & payment-service
    user-service & product-service & order-service & payment-service --> postgres
    user-service & product-service & order-service & payment-service --> kafka
    product-service & api-gateway --> redis
    prometheus -. scrape .-> api-gateway & user-service & product-service & order-service & payment-service
    alloy -. docker logs .-> loki
    grafana --> prometheus & loki & tempo
  end
```

The monitoring, Keycloak and quality profiles are configured but have not been tested yet.

## Kubernetes (planned, not built)

Postponed until the local run is settled. The plan is a Helm chart under `deploy/helm/ecommerce`
for a local **k3d** cluster: Deployments and Services for the six applications, StatefulSets with
PVCs for PostgreSQL and Kafka, Redis, ConfigMap, Secret, Ingress, probes and resource
requests/limits. No cloud resources will be required.

## CI/CD (planned, not built)

Postponed for the same reason. The plan is GitHub Actions on GitHub-hosted runners, with no
registry push.
