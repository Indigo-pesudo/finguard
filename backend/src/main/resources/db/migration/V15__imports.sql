-- One row for each finished import of a CSV file. The file itself is not kept.
CREATE TABLE imports (
    id              UUID        NOT NULL,
    organization_id UUID        NOT NULL,
    kind            VARCHAR(20) NOT NULL,
    -- Chosen by the browser once per check, so sending the import twice saves it once.
    idempotency_key UUID        NOT NULL,
    request_hash    CHAR(64)    NOT NULL,
    added           INTEGER     NOT NULL,
    -- Possible duplicates that the user did not want.
    left_out        INTEGER     NOT NULL,
    imported_by     UUID        NOT NULL,
    imported_at     TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_imports PRIMARY KEY (id),
    CONSTRAINT uq_imports_idempotency_key UNIQUE (organization_id, idempotency_key),
    CONSTRAINT fk_imports_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
    CONSTRAINT fk_imports_imported_by FOREIGN KEY (imported_by) REFERENCES users (id),
    CONSTRAINT ck_imports_kind CHECK (kind IN ('CONTACTS', 'EXPENSES')),
    CONSTRAINT ck_imports_counts CHECK (added > 0 AND left_out >= 0)
);

REVOKE UPDATE, DELETE ON imports FROM finguard_app;
