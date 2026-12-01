#!/usr/bin/env bash
# Runs a k6 script in a container on the Compose network.
#   ./scripts/run-k6.sh product-listing
#   VUS=10 DURATION=1m ./scripts/run-k6.sh checkout
set -euo pipefail
script="${1:?usage: run-k6.sh <script-name-without-.js>}"
root="$(cd "$(dirname "$0")/.." && pwd)"
if command -v cygpath >/dev/null 2>&1; then
  root="$(cygpath -m "$root")"
  export MSYS_NO_PATHCONV=1
fi
exec docker run --rm --network "${NETWORK:-ecommerce_default}" -v "$root/tests/performance:/scripts:ro" \
  grafana/k6:1.2.3 run -e BASE_URL=http://api-gateway:8080 \
  -e VUS="${VUS:-5}" -e DURATION="${DURATION:-30s}" "/scripts/$script.js"
