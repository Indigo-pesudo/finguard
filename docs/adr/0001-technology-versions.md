# 1. Technology versions

- **Status:** accepted
- **Date:** 2026-12-26

## Context

The newest version of every tool does not always work with the others. Phase 0 had to
prove a compatible set with real builds before locking it.

## Decision

- Java 25, Maven 3.9.16 (through the Maven Wrapper), Spring Boot 4.2.1
- PostgreSQL 18.7, for development and tests
- Node.js 26, React 19.3.1, Vite 8.4.6, TypeScript 5.9.3, Tailwind CSS 4.3.5

Spring Boot's parent POM sets backend library versions. `frontend/package-lock.json`
sets every frontend version. shadcn/ui uses its default Base UI components.

## Why not the newest?

- **TypeScript 7.1:** `typescript-eslint` 8.77 requires below 6.1, and
  `openapi-typescript` 7.13, planned for Phase 3, requires 5.x.
- **PostgreSQL 19:** Flyway's current source recognises versions up to 18.

## Consequences

- Dependabot does not propose major TypeScript upgrades, or any PostgreSQL upgrade.
- The backend JVM runs in UTC. PostgreSQL 18.7 rejects the legacy zone name
  `Asia/Calcutta`, which Java reports on Windows in India.

## Updating PostgreSQL by hand

Check for new releases about every three months, or sooner for a security fix.

**Minor update, such as 18.7 to 18.8**

1. Read the release notes at <https://www.postgresql.org/docs/release/>.
2. Change the version in `compose.yaml`, `TestcontainersConfiguration.java` and this record.
3. Run the backend checks, then `docker compose up -d --wait`. Existing data is kept.

**Major update, such as 18 to 19**

1. Confirm that the Flyway version managed by Spring Boot supports it.
2. Back up any data you need with `pg_dump`. A new major version cannot read the old volume.
3. Make the same changes as above, then recreate the volume and restore the data.
4. Record the decision in a new ADR.
