-- Customers and vendors of a business.

CREATE TABLE contacts (
    id              UUID         NOT NULL,
    organization_id UUID         NOT NULL,
    name            VARCHAR(200) NOT NULL,
    customer        BOOLEAN      NOT NULL,
    vendor          BOOLEAN      NOT NULL,
    state_code      CHAR(2)      NOT NULL,
    gstin           CHAR(15),
    address         VARCHAR(500),
    -- Contacts are archived, not deleted, because invoices and expenses will refer to them.
    archived_at     TIMESTAMPTZ,
    version         BIGINT       NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_contacts PRIMARY KEY (id),
    -- The target for later foreign keys, so an invoice cannot use another business's contact.
    CONSTRAINT uq_contacts_organization_id UNIQUE (organization_id, id),
    CONSTRAINT fk_contacts_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
    CONSTRAINT ck_contacts_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_contacts_address_not_blank CHECK (btrim(address) <> ''),
    CONSTRAINT ck_contacts_customer_or_vendor CHECK (customer OR vendor),
    CONSTRAINT ck_contacts_state_code CHECK (state_code ~ '^[0-9]{2}$'),
    CONSTRAINT ck_contacts_gstin_matches_state CHECK (left(gstin, 2) = state_code)
);
CREATE INDEX ix_contacts_organization_name ON contacts (organization_id, lower(name), id);

REVOKE DELETE ON contacts FROM finguard_app;
