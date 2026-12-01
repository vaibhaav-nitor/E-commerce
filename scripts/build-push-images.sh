#!/usr/bin/env bash
# Builds the six application images for AKS (linux/amd64) and pushes them to your registry.
# Sign in to the registry first, for example:  az acr login --name <registry>
#
#   ./scripts/build-push-images.sh myregistry.azurecr.io 1.0.0
#   PUSH=false ./scripts/build-push-images.sh myregistry.azurecr.io 1.0.0
set -euo pipefail

registry="${1:?usage: build-push-images.sh <registry> <tag>}"
tag="${2:?usage: build-push-images.sh <registry> <tag>}"
repository="${REPOSITORY:-ecommerce}"
cd "$(dirname "$0")/.."

for entry in \
  "frontend|frontend|frontend/Dockerfile" \
  "api-gateway|.|api-gateway/Dockerfile" \
  "user-service|.|backend/user-service/Dockerfile" \
  "product-service|.|backend/product-service/Dockerfile" \
  "order-service|.|backend/order-service/Dockerfile" \
  "payment-service|.|backend/payment-service/Dockerfile"; do
  IFS='|' read -r name context dockerfile <<<"$entry"
  reference="$registry/$repository/$name:$tag"
  echo "==> Building $reference"
  docker build --platform linux/amd64 -f "$dockerfile" -t "$reference" "$context"
  if [ "${PUSH:-true}" = "true" ]; then
    echo "==> Pushing $reference"
    docker push "$reference"
  fi
done
