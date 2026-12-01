#!/bin/sh
# Creates one database and one owner role per service. Runs automatically when the data volume is
# first created. It is idempotent, so it can also be re-run by hand:
#   docker compose exec postgres sh /docker-entrypoint-initdb.d/01-create-databases.sh
set -eu

create_service_database() {
    psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
        -v db="$1" -v owner="$2" -v password="$3" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'owner', :'password')
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = :'owner') \gexec

SELECT format('CREATE DATABASE %I OWNER %I', :'db', :'owner')
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = :'db') \gexec

-- Without this, every role could connect to every database.
SELECT format('REVOKE ALL ON DATABASE %I FROM PUBLIC', :'db') \gexec
SQL
}

create_service_database user_db    user_service    "$USER_DB_PASSWORD"
create_service_database product_db product_service "$PRODUCT_DB_PASSWORD"
create_service_database order_db   order_service   "$ORDER_DB_PASSWORD"
create_service_database payment_db payment_service "$PAYMENT_DB_PASSWORD"
