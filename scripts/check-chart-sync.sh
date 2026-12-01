#!/usr/bin/env bash
# The chart carries a copy of the database setup script; fail if the two drift apart.
set -euo pipefail
cd "$(dirname "$0")/.."
diff --strip-trailing-cr \
  infrastructure/postgres/init/01-create-databases.sh \
  deploy/helm/ecommerce/files/01-create-databases.sh \
  && echo "chart database script is in sync"
