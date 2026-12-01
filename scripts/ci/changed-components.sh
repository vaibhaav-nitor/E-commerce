#!/usr/bin/env bash
# Reads changed file paths on stdin and prints, in GITHUB_OUTPUT format, what must be rebuilt.
#   git diff --name-only origin/main...HEAD | ./scripts/ci/changed-components.sh
#   echo ALL | ./scripts/ci/changed-components.sh
set -euo pipefail

services=(user-service product-service order-service payment-service)
declare -A modules=() images=()
frontend=false
runtime=false
deploy=false

add_service() {
  modules["backend/$1"]=1
  images["$1"]=1
  runtime=true
}
add_gateway() {
  modules["api-gateway"]=1
  images["api-gateway"]=1
  runtime=true
}
add_frontend() {
  frontend=true
  images["frontend"]=1
  runtime=true
}
add_everything() {
  for s in "${services[@]}"; do add_service "$s"; done
  add_gateway
  add_frontend
  deploy=true
}

while IFS= read -r file || [ -n "$file" ]; do
  file="${file%$'\r'}"
  case "$file" in
    ALL | pom.xml | .github/workflows/* | scripts/ci/*) add_everything ;;
    # The shared library is part of all four services, but not of the gateway.
    backend/platform-common/*) for s in "${services[@]}"; do add_service "$s"; done ;;
    backend/user-service/*) add_service user-service ;;
    backend/product-service/*) add_service product-service ;;
    backend/order-service/*) add_service order-service ;;
    backend/payment-service/*) add_service payment-service ;;
    api-gateway/*) add_gateway ;;
    frontend/*) add_frontend ;;
    .dockerignore)
      for s in "${services[@]}"; do add_service "$s"; done
      add_gateway
      ;;
    infrastructure/postgres/*) runtime=true; deploy=true ;;
    docker-compose.yml | infrastructure/* | tests/system/* | tests/e2e/*) runtime=true ;;
    deploy/* | scripts/check-chart-sync.sh) deploy=true ;;
  esac
done

json_array() {
  local out="" item
  for item in "$@"; do out+="${out:+,}$item"; done
  printf '[%s]' "$out"
}

module_items=()
for m in "${services[@]/#/backend/}" api-gateway; do
  if [ -n "${modules[$m]:-}" ]; then module_items+=("\"$m\""); fi
done

image_items=()
for name in frontend api-gateway "${services[@]}"; do
  [ -n "${images[$name]:-}" ] || continue
  case "$name" in
    frontend) context=frontend; dockerfile=frontend/Dockerfile ;;
    api-gateway) context=.; dockerfile=api-gateway/Dockerfile ;;
    *) context=.; dockerfile="backend/$name/Dockerfile" ;;
  esac
  image_items+=("{\"name\":\"$name\",\"context\":\"$context\",\"dockerfile\":\"$dockerfile\"}")
done

echo "modules=$(json_array ${module_items[@]+"${module_items[@]}"})"
echo "images=$(json_array ${image_items[@]+"${image_items[@]}"})"
echo "frontend=$frontend"
echo "runtime=$runtime"
echo "deploy=$deploy"
