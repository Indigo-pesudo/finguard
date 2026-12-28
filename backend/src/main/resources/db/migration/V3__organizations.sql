-- Businesses (tenants), who belongs to them, and the history of changes.

CREATE TABLE organizations (
    id                UUID         NOT NULL,
    legal_name        VARCHAR(200) NOT NULL,
    address           VARCHAR(500) NOT NULL,
    state_code        CHAR(2)      NOT NULL,
    gst_status        VARCHAR(20)  NOT NULL,
    gstin             CHAR(15),
    invoice_prefix    VARCHAR(4)   NOT NULL,
    round_off_enabled BOOLEAN      NOT NULL,
    version           BIGINT       NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_organizations PRIMARY KEY (id),
    CONSTRAINT ck_organizations_legal_name_not_blank CHECK (btrim(legal_name) <> ''),
    CONSTRAINT ck_organizations_address_not_blank CHECK (btrim(address) <> ''),
    CONSTRAINT ck_organizations_state_code CHECK (state_code ~ '^[0-9]{2}$'),
    CONSTRAINT ck_organizations_gst_status CHECK (gst_status IN ('UNREGISTERED', 'REGULAR', 'COMPOSITION')),
    -- Registered businesses have a GSTIN and others do not.
    CONSTRAINT ck_organizations_gstin_matches_status CHECK ((gst_status = 'UNREGISTERED') = (gstin IS NULL)),
    -- A GSTIN starts with the code of the state it was issued in.
    CONSTRAINT ck_organizations_gstin_matches_state CHECK (left(gstin, 2) = state_code),
    CONSTRAINT ck_organizations_invoice_prefix CHECK (invoice_prefix ~ '^[A-Z0-9]{1,4}$')
);

CREATE TABLE memberships (
    id              UUID        NOT NULL,
    organization_id UUID        NOT NULL,
    user_id         UUID        NOT NULL,
    role            VARCHAR(20) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_memberships PRIMARY KEY (id),
    CONSTRAINT uq_memberships_organization_user UNIQUE (organization_id, user_id),
    CONSTRAINT fk_memberships_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
    CONSTRAINT fk_memberships_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_memberships_role CHECK (role IN ('OWNER', 'ACCOUNTANT', 'VIEWER'))
);
CREATE INDEX ix_memberships_user_id ON memberships (user_id);

CREATE TABLE audit_events (
    id              UUID         NOT NULL,
    organization_id UUID         NOT NULL,
    occurred_at     TIMESTAMPTZ  NOT NULL,
    actor_id        UUID         NOT NULL,
    -- Kept as it was at the time, so history does not change with the user's profile.
    actor_name      VARCHAR(100) NOT NULL,
    action          VARCHAR(50)  NOT NULL,
    record_type     VARCHAR(50)  NOT NULL,
    record_id       UUID         NOT NULL,
    -- {"field": {"before": ..., "after": ...}}
    changes         JSONB        NOT NULL,
    CONSTRAINT pk_audit_events PRIMARY KEY (id),
    CONSTRAINT fk_audit_events_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
    CONSTRAINT fk_audit_events_actor FOREIGN KEY (actor_id) REFERENCES users (id)
);
CREATE INDEX ix_audit_events_organization_newest ON audit_events (organization_id, occurred_at DESC, id DESC);

-- History is append-only: the application can add and read events, but never change or remove them.
REVOKE UPDATE, DELETE ON audit_events FROM finguard_app;
