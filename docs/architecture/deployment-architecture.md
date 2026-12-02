# Deployment architecture

## Docker Compose (primary runtime)

| Profile | Services |
|---|---|
| (default) | postgres, redis, kafka, user/product/order/payment-service, api-gateway, frontend |
| `keycloak` | Keycloak with an imported local realm |
| `monitoring` | Prometheus, Loki, Alloy (log shipper), Tempo |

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
  end
```

The monitoring and Keycloak profiles are configured but have not been tested yet.

## Kubernetes and AKS

`deploy/helm/ecommerce` installs the platform on AKS or a local cluster: Deployments and Services
for the six applications, StatefulSets with PersistentVolumeClaims for PostgreSQL and Kafka, Redis,
ConfigMap, Secret, probes and resource requests/limits. There is **no Ingress** (by request); the
website uses a `LoadBalancer` Service on AKS, internal by default. See
[../aks-deployment.md](../aks-deployment.md).

```mermaid
flowchart LR
  U[Users on the virtual network] --> LB[internal load balancer]
  subgraph AKS namespace
    LB --> F[frontend] --> G[api-gateway]
    G --> S[four services]
    S --> PG[(postgres<br/>StatefulSet + disk)]
    S --> K[(kafka<br/>StatefulSet + disk)]
    S --> R[(redis)]
  end
  ACR[Azure Container Registry] -. images .-> F & G & S
```

## CI/CD

GitHub Actions on GitHub-hosted runners; no registry push. See [../ci-cd.md](../ci-cd.md).
