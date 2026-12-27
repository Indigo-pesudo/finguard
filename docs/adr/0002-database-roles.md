# 2. Separate database roles

- **Status:** accepted
- **Date:** 2026-12-26

## Context

The PostgreSQL image creates one superuser. If the application used it, a single bug such
as SQL injection could change or destroy anything in the database.

## Decision

- **`postgres`:** superuser, used only by `docker/postgres/init/01-create-roles.sh` when a
  new database is created.
- **`finguard_migrator`:** owns the database. Only Flyway uses it.
- **`finguard_app`:** used by the running application. It can read and write rows in tables
  that Flyway creates, but cannot create, alter, truncate or drop them, or see Flyway's history.

Tests use the same script and roles, so a missing permission fails the build.

## Consequences

- Migrations for append-only tables, such as the audit log, should also revoke `UPDATE` and
  `DELETE` from `finguard_app`.
- Flyway runs inside the backend at startup, so that process still receives both passwords,
  and in development the shared `.env` also holds the superuser password. The database
  separates the roles; the process does not. A public deployment should run migrations as a
  separate step and give the application only its own password.
- Roles are created only with a new volume. Changing a password in `.env` later has no effect
  on an existing database.
