-- Feature tables arrive with their own phases.
-- Never edit a migration after it has been shared: add a new one instead.
COMMENT ON SCHEMA public IS 'FinGuard application schema, managed by Flyway';

-- Flyway runs as finguard_migrator. Tables it creates from now on can be read and written by the
-- application, but not altered or dropped. Append-only tables should also REVOKE UPDATE, DELETE.
-- Flyway's own history table already exists, so the application gets no access to it.
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO finguard_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO finguard_app;
