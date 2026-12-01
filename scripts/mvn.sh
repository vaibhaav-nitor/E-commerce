#!/usr/bin/env bash
# Runs Maven inside a JDK 21 container, so no local JDK or Maven is needed.
# The Docker socket is mounted for Testcontainers.
#   ./scripts/mvn.sh -B verify
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
# Git Bash on Windows needs a Windows-style path and no argument rewriting.
if command -v cygpath >/dev/null 2>&1; then
  root="$(cygpath -m "$root")"
  export MSYS_NO_PATHCONV=1
fi
exec docker run --rm \
  -v "$root:/workspace" \
  -v ecommerce-m2:/root/.m2 \
  -v /var/run/docker.sock:/var/run/docker.sock \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal \
  --add-host host.docker.internal:host-gateway \
  -w /workspace \
  maven:3.9.11-eclipse-temurin-21 mvn "$@"
