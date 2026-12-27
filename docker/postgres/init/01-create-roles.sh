#!/bin/bash
# Runs once, as the PostgreSQL superuser, when the database volume is first created.
#   finguard_migrator  owns the database; only Flyway uses it, to change tables
#   finguard_app       used by the running application; receives its rights in V1__baseline.sql
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  -v db="$POSTGRES_DB" \
  -v migration_password="${MIGRATION_DB_PASSWORD:?MIGRATION_DB_PASSWORD is not set}" \
  -v app_password="${APP_DB_PASSWORD:?APP_DB_PASSWORD is not set}" <<'SQL'
CREATE ROLE finguard_migrator LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'migration_password';
CREATE ROLE finguard_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'app_password';

ALTER DATABASE :"db" OWNER TO finguard_migrator;
REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"db" TO finguard_app;
SQL
