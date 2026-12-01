# Deploying to AKS

This guide installs the whole platform into **an existing AKS cluster** with the Helm chart in
[`deploy/helm/ecommerce`](../deploy/helm/ecommerce). PostgreSQL, Kafka and Redis run **inside the
cluster**. There is **no Ingress**: the website is exposed by a Kubernetes `LoadBalancer` Service.

Nothing here creates Azure resources by itself, but AKS, the registry, disks and load balancers
can all cost money.

> This is a testing platform with simulated payments. Do not use it for real customers or data.

- [What gets installed](#what-gets-installed)
- [Before you start](#before-you-start)
- [Deploy](#deploy)
- [Check the deployment](#check-the-deployment)
- [Settings](#settings)
- [Using a deployment tool (DaaS)](#using-a-deployment-tool-daas)
- [Data, upgrades and removal](#data-upgrades-and-removal)
- [Security checklist](#security-checklist)
- [Troubleshooting](#troubleshooting)
- [Try it locally first](#try-it-locally-first)
- [What has been tested](#what-has-been-tested)

## What gets installed

| Workload | Kind | Storage | Memory request / limit |
|---|---|---|---|
| frontend | Deployment | none | 32Mi / 128Mi |
| api-gateway and four services | Deployment (5) | none | 512Mi / 768Mi each |
| postgres | StatefulSet | PersistentVolumeClaim, 8Gi | 256Mi / 768Mi |
| kafka | StatefulSet | PersistentVolumeClaim, 8Gi | 768Mi / 1Gi |
| redis | Deployment | none (cache only) | 32Mi / 128Mi |

In total the pods **request** about 0.9 vCPU and 3.6 GiB, and are **limited** to about 5.75 GiB of
memory. Leave room for AKS system pods; one node with 4 vCPU and 16 GiB is a comfortable start.

## Before you start

- An AKS cluster (amd64 Linux nodes) and an Azure Container Registry (ACR).
- On your computer: Azure CLI, `kubectl`, Helm 3, and Docker.
- Permission to push to the registry, and to create workloads in a namespace.

## Deploy

The examples use PowerShell. Set your names first:

```powershell
$RG       = "<resource-group>"
$CLUSTER  = "<aks-cluster-name>"
$ACR      = "<registry-name>"          # without .azurecr.io
$NS       = "shop"
$TAG      = "1.0.0"
```

### 1. Connect

```powershell
az login
az aks get-credentials --resource-group $RG --name $CLUSTER
kubectl config get-contexts
$CTX = $CLUSTER                         # the context name shown for your cluster
```

The commands below always name the context, so they cannot hit another cluster by mistake.

### 2. Let AKS pull from the registry

Needs Owner (or equivalent role-assignment) rights; ask your platform team if it fails.

```powershell
az aks update --resource-group $RG --name $CLUSTER --attach-acr $ACR
```

If you cannot attach the registry, create an image pull secret and list it in `imagePullSecrets`.

### 3. Build and push the images

```powershell
az acr login --name $ACR
.\scripts\build-push-images.ps1 -Registry "$ACR.azurecr.io" -Tag $TAG
```

On Bash: `./scripts/build-push-images.sh <registry>.azurecr.io 1.0.0`.

The Dockerfiles use BuildKit cache mounts, so build with Docker as above. Other builders,
including `az acr build`, have not been tested with them. If your network blocks Docker Hub, the
base images can be replaced with `--build-arg` (`MAVEN_IMAGE`, `RUNTIME_IMAGE`, `NODE_IMAGE`,
`NGINX_IMAGE`), and the database, Kafka and Redis images with the chart's `infraImages` values.
Those three must be available to the cluster too.

### 4. Create the namespace and the secrets

```powershell
kubectl --context $CTX create namespace $NS
.\scripts\create-k8s-secret.ps1 -Context $CTX -Namespace $NS
```

The script creates `ecommerce-secrets` with random passwords. It never overwrites an existing
Secret, because the database keeps the passwords it was first created with.

To create it another way (for example from Azure Key Vault), provide these keys:

| Key | Purpose |
|---|---|
| `postgres-admin-password` | PostgreSQL `postgres` user |
| `user-db-password`, `product-db-password`, `order-db-password`, `payment-db-password` | One per service database |
| `redis-password` | Redis |
| `payment-webhook-secret` | Mock webhook signing, at least 16 characters |
| `seed-admin-password` | `admin@example.com` |
| `seed-user-password` | `alice@`, `bob@`, `carol@example.com` |
| `jwt-private-key` | Optional base64 PKCS#8 RSA key |

The two `seed-` passwords must not contain a single quote or `${`. The chart cannot check this for
a Secret you create yourself.

### 5. Install

Check the registry and storage class first:

```powershell
kubectl --context $CTX get storageclass     # values-aks.yaml expects managed-csi

helm upgrade --install ecommerce deploy/helm/ecommerce `
  --kube-context $CTX --namespace $NS `
  -f deploy/helm/ecommerce/values-aks.yaml `
  --set image.registry="$ACR.azurecr.io" --set image.tag=$TAG `
  --wait --timeout 15m
```

The first start takes a few minutes. Watch with `kubectl --context $CTX -n $NS get pods -w`.

### 6. Open the website

```powershell
kubectl --context $CTX -n $NS get service frontend
```

`values-aks.yaml` creates an **internal** load balancer. Its `EXTERNAL-IP` is a private address,
reachable from the virtual network and networks connected to it (VPN, peering, a jump box).
Open `http://<EXTERNAL-IP>/`.

For a quick check from your own computer, with no network access to the VNet:

```powershell
kubectl --context $CTX -n $NS port-forward service/frontend 3000:80
# then open http://localhost:3000
```

Read the admin password (account `admin@example.com`):

```powershell
$encoded = kubectl --context $CTX -n $NS get secret ecommerce-secrets -o jsonpath='{.data.seed-admin-password}'
[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($encoded))
```

## Check the deployment

The system tests can run against AKS. They call the **gateway**, so forward it to your computer
(keep this running in its own window):

```powershell
kubectl --context $CTX -n $NS port-forward service/api-gateway 18080:8080
```

Then:

```powershell
cd tests\system
$env:API_URL = "http://localhost:18080"
$env:K8S_CONTEXT = $CTX
$env:K8S_NAMESPACE = $NS
$env:SEED_ADMIN_PASSWORD = "<admin password from above>"
npm run smoke
npm run negative
```

Both **add test data**. `npm run resilience` also works on Kubernetes: it scales workloads to zero,
including the database, and deletes every pod once. **Run it only on a disposable environment.** A
port-forward ends when its pod is replaced, so run the resilience tests against an address that
survives restarts, such as a gateway `LoadBalancer` or `NodePort`.

## Settings

Override with `--set` or your own values file. The main ones:

| Value | Default | Notes |
|---|---|---|
| `image.registry`, `image.tag` | placeholder, `1.0.0` | Required |
| `storageClassName` | `managed-csi` (AKS file) | |
| `secrets.existingSecret` | `ecommerce-secrets` (AKS file) | |
| `frontend.service.type` | `LoadBalancer` (AKS file) | `ClusterIP` to use only port-forward |
| `frontend.service.annotations` | internal load balancer | |
| `frontend.service.loadBalancerSourceRanges` | `[]` | Restrict client networks |
| `config.seedData` | `true` | `false` means **no admin account** exists |
| `config.paymentSimulationEnabled` | `true` | |
| `config.orderPaymentTimeout` | `PT15M` | |
| `config.corsAllowedOrigins` | empty | See below |
| `config.trustedProxyHops` | `1` | Increase for each extra proxy in front |
| `postgres.storage`, `kafka.storage` | `8Gi` | Set before the first install |
| `replicas` | `1` | Keep at 1: event ordering assumes one instance |
| `infraImages.*` | Docker Hub images | Point at a mirror if needed |

The chart sets all in-cluster addresses itself (database URLs, Kafka, Redis, service URLs, the
website's gateway address) and disables Kubernetes service links.

**`config.corsAllowedOrigins`:** leave it empty when browsers reach the website's Service directly.
If you later put something in front of it that terminates HTTPS, set it to the public address, for
example `https://shop.example.com`; otherwise sign-in is likely to fail with `403`.

### External database instead of in-cluster

Set `postgres.enabled=false`, `externalDatabase.host`, and `externalDatabase.jdbcParameters`. You
must create the four databases and users yourself, following
[`01-create-databases.sh`](../deploy/helm/ecommerce/files/01-create-databases.sh).
**This path has not been tested.**

## Using a deployment tool (DaaS)

The requirements of your deployment tool were not known when this was written. The chart is a
standard Helm 3 chart with no Ingress and no custom resource definitions.

- **If it accepts a chart:** package it with `helm package deploy/helm/ecommerce`, and give it your
  values file.
- **If it needs plain YAML:** render it. With `existingSecret`, no passwords end up in the file.

```powershell
helm template ecommerce deploy/helm/ecommerce --namespace shop `
  -f deploy/helm/ecommerce/values-aks.yaml `
  --set image.registry="<registry>.azurecr.io" > ecommerce-aks.yaml
```

Render with the same namespace you will deploy into: the website's gateway address contains it.

Ask your platform team whether policies restrict image sources, in-cluster databases,
`LoadBalancer` Services, storage classes or resource limits.

## Data, upgrades and removal

- PostgreSQL and Kafka data live on PersistentVolumeClaims and survive pod restarts and upgrades.
- There is **one copy** of each, with **no replication and no automatic backup**. Node
  maintenance causes a short outage.
- Back up the databases:

  ```powershell
  kubectl --context $CTX -n $NS exec statefulset/postgres -- pg_dumpall -U postgres > backup.sql
  ```

  The file contains password hashes; store it accordingly.
- **Upgrade:** push a new tag, then repeat the `helm upgrade` command with it. Each service is
  stopped before its new version starts, so expect a brief interruption. Database migrations only
  move forward: `helm rollback` restores manifests, not the database.
- **Uninstall:** `helm uninstall ecommerce --kube-context $CTX -n $NS` keeps the volume claims and
  your Secret.
- **Delete all data:** delete the claims (`kubectl ... delete pvc data-postgres-0 data-kafka-0`) or
  the namespace. **This cannot be undone** with the default storage class.
- Changing a password in the Secret later does **not** change it inside PostgreSQL.

## Security checklist

- [ ] Secrets are random, not the public local defaults.
- [ ] The load balancer is internal, or restricted with `loadBalancerSourceRanges`.
- [ ] You accept that the site is **plain HTTP**. Without Ingress there is no TLS termination, so
      do not expose it publicly with passwords you care about.
- [ ] Decide whether sample accounts and payment simulation should stay enabled.
- [ ] Kafka has no authentication or encryption. Consider network policies if other teams share
      the cluster; the chart does not create any.

## Troubleshooting

```powershell
kubectl --context $CTX -n $NS get pods
kubectl --context $CTX -n $NS describe pod <pod>
kubectl --context $CTX -n $NS logs deployment/order-service
kubectl --context $CTX -n $NS get events --sort-by=.lastTimestamp
```

| Symptom | Likely cause |
|---|---|
| `ImagePullBackOff` | Registry not attached, wrong tag, or Docker Hub blocked for the database, Kafka or Redis image |
| `exec format error` | Images built for the wrong CPU; use the provided script (linux/amd64) |
| Pods `Pending` | Not enough node CPU or memory, or the storage class does not exist (`describe` shows which) |
| `CreateContainerConfigError` | The Secret is missing or lacks a key |
| A service waits in `Init` | It is waiting for PostgreSQL or Kafka; check those pods |
| `password authentication failed` | The Secret changed after the database volume was created |
| `EXTERNAL-IP` stays `<pending>` | Check the Service events; the cluster identity may lack network permissions |
| Sign-in returns `403` | Something in front changes the address or scheme; set `config.corsAllowedOrigins` |

## Try it locally first

With [kind](https://kind.sigs.k8s.io/):

```bash
docker compose build
kind create cluster --name ecommerce-test --config deploy/kind/cluster.yaml
for s in frontend api-gateway user-service product-service order-service payment-service; do
  kind load docker-image "ecommerce/$s:1.0.0" --name ecommerce-test
done
kubectl --context kind-ecommerce-test create namespace shop
helm upgrade --install ecommerce deploy/helm/ecommerce --kube-context kind-ecommerce-test \
  -n shop -f deploy/helm/ecommerce/values-local.yaml --wait --timeout 15m
# website http://localhost:13000, API http://localhost:18080
kind delete cluster --name ecommerce-test      # removes the cluster and its data
```

The cluster pulls the PostgreSQL, Kafka and Redis images itself. k3d should work too, with its own
port mappings, but has not been tested.

## What has been tested

See [Project status](../README.md#project-status) in the README. **The chart has not been installed
on a real AKS cluster.** Azure-specific behaviour — the registry attachment, Azure Disk volumes and
the internal load balancer — can only be confirmed there.
