-- Tax rates of a business, and draft invoices. Issuing, numbering and voiding come in a later migration.

CREATE TABLE tax_rates (
    id              UUID         NOT NULL,
    organization_id UUID         NOT NULL,
    name            VARCHAR(50)  NOT NULL,
    treatment       VARCHAR(20)  NOT NULL,
    effective_from  DATE         NOT NULL,
    effective_to    DATE,
    -- Rates are never edited. A changed rate is retired and a new one is added.
    retired_at      TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_tax_rates PRIMARY KEY (id),
    CONSTRAINT uq_tax_rates_organization_id UNIQUE (organization_id, id),
    CONSTRAINT fk_tax_rates_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
    CONSTRAINT ck_tax_rates_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_tax_rates_treatment CHECK (treatment IN ('TAXABLE', 'NIL_RATED', 'EXEMPT')),
    CONSTRAINT ck_tax_rates_dates CHECK (effective_to >= effective_from)
);

-- A taxable 18% rate has three rows: CGST 9% and SGST 9% within a state, and IGST 18% between states.
CREATE TABLE tax_rate_components (
    organization_id UUID          NOT NULL,
    tax_rate_id     UUID          NOT NULL,
    supply_type     VARCHAR(20)   NOT NULL,
    tax_type        VARCHAR(10)   NOT NULL,
    percentage      NUMERIC(6, 3) NOT NULL,
    CONSTRAINT pk_tax_rate_components PRIMARY KEY (tax_rate_id, tax_type),
    CONSTRAINT fk_tax_rate_components_rate FOREIGN KEY (organization_id, tax_rate_id)
        REFERENCES tax_rates (organization_id, id),
    CONSTRAINT ck_tax_rate_components_type CHECK (
        (supply_type = 'INTRA_STATE' AND tax_type IN ('CGST', 'SGST'))
        OR (supply_type = 'INTER_STATE' AND tax_type = 'IGST')),
    CONSTRAINT ck_tax_rate_components_percentage CHECK (percentage > 0 AND percentage <= 100)
);

CREATE TABLE invoices (
    id               UUID           NOT NULL,
    organization_id  UUID           NOT NULL,
    customer_id      UUID           NOT NULL,
    status           VARCHAR(10)    NOT NULL,
    invoice_date     DATE           NOT NULL,
    due_date         DATE           NOT NULL,
    place_of_supply  CHAR(2)        NOT NULL,
    -- Null when the business cannot charge GST.
    supply_type      VARCHAR(20),
    gross_total      NUMERIC(14, 2) NOT NULL,
    discount_total   NUMERIC(14, 2) NOT NULL,
    taxable_total    NUMERIC(14, 2) NOT NULL,
    tax_total        NUMERIC(14, 2) NOT NULL,
    round_off_amount NUMERIC(14, 2) NOT NULL,
    total            NUMERIC(14, 2) NOT NULL,
    version          BIGINT         NOT NULL,
    created_at       TIMESTAMPTZ    NOT NULL,
    updated_at       TIMESTAMPTZ    NOT NULL,
    CONSTRAINT pk_invoices PRIMARY KEY (id),
    CONSTRAINT uq_invoices_organization_id UNIQUE (organization_id, id),
    CONSTRAINT fk_invoices_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
    CONSTRAINT fk_invoices_customer FOREIGN KEY (organization_id, customer_id)
        REFERENCES contacts (organization_id, id),
    CONSTRAINT ck_invoices_status CHECK (status IN ('DRAFT')),
    CONSTRAINT ck_invoices_dates CHECK (due_date >= invoice_date),
    CONSTRAINT ck_invoices_place_of_supply CHECK (place_of_supply ~ '^[0-9]{2}$'),
    CONSTRAINT ck_invoices_supply_type CHECK (supply_type IN ('INTRA_STATE', 'INTER_STATE')),
    CONSTRAINT ck_invoices_no_tax_without_gst CHECK (supply_type IS NOT NULL OR tax_total = 0),
    -- The database repeats the arithmetic, so a wrong total cannot be saved.
    CONSTRAINT ck_invoices_taxable_total CHECK (taxable_total = gross_total - discount_total),
    CONSTRAINT ck_invoices_total CHECK (total = taxable_total + tax_total + round_off_amount),
    CONSTRAINT ck_invoices_round_off CHECK (abs(round_off_amount) <= 0.50),
    CONSTRAINT ck_invoices_not_negative CHECK (taxable_total >= 0 AND tax_total >= 0 AND total >= 0)
);
CREATE INDEX ix_invoices_customer ON invoices (organization_id, customer_id);

CREATE TABLE invoice_lines (
    id              UUID           NOT NULL,
    organization_id UUID           NOT NULL,
    invoice_id      UUID           NOT NULL,
    position        INTEGER        NOT NULL,
    description     VARCHAR(500)   NOT NULL,
    hsn_sac         VARCHAR(8),
    quantity        NUMERIC(12, 3) NOT NULL,
    unit            VARCHAR(20),
    unit_price      NUMERIC(14, 4) NOT NULL,
    gross           NUMERIC(14, 2) NOT NULL,
    discount_type   VARCHAR(10),
    discount_value  NUMERIC(14, 2),
    discount_amount NUMERIC(14, 2) NOT NULL,
    taxable_amount  NUMERIC(14, 2) NOT NULL,
    -- The rate columns are all null when the business cannot charge GST. The name is a copy.
    tax_rate_id     UUID,
    tax_rate_name   VARCHAR(50),
    tax_treatment   VARCHAR(20),
    tax_amount      NUMERIC(14, 2) NOT NULL,
    total           NUMERIC(14, 2) NOT NULL,
    CONSTRAINT pk_invoice_lines PRIMARY KEY (id),
    CONSTRAINT uq_invoice_lines_organization_id UNIQUE (organization_id, id),
    -- Checked at commit, because saving a draft adds the new lines before removing the old ones.
    CONSTRAINT uq_invoice_lines_position UNIQUE (invoice_id, position) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT fk_invoice_lines_invoice FOREIGN KEY (organization_id, invoice_id)
        REFERENCES invoices (organization_id, id),
    CONSTRAINT fk_invoice_lines_tax_rate FOREIGN KEY (organization_id, tax_rate_id)
        REFERENCES tax_rates (organization_id, id),
    CONSTRAINT ck_invoice_lines_description_not_blank CHECK (btrim(description) <> ''),
    CONSTRAINT ck_invoice_lines_hsn_sac CHECK (hsn_sac ~ '^[0-9]{4,8}$'),
    CONSTRAINT ck_invoice_lines_quantity CHECK (quantity > 0),
    CONSTRAINT ck_invoice_lines_unit_price CHECK (unit_price >= 0),
    CONSTRAINT ck_invoice_lines_discount_type CHECK (discount_type IN ('AMOUNT', 'PERCENTAGE')),
    CONSTRAINT ck_invoice_lines_discount_complete CHECK ((discount_type IS NULL) = (discount_value IS NULL)),
    CONSTRAINT ck_invoice_lines_discount_range CHECK (discount_amount >= 0 AND discount_amount <= gross),
    CONSTRAINT ck_invoice_lines_tax_rate_complete CHECK (
        (tax_rate_id IS NULL) = (tax_rate_name IS NULL) AND (tax_rate_id IS NULL) = (tax_treatment IS NULL)),
    CONSTRAINT ck_invoice_lines_tax_treatment CHECK (tax_treatment IN ('TAXABLE', 'NIL_RATED', 'EXEMPT')),
    CONSTRAINT ck_invoice_lines_tax_only_if_taxable CHECK (
        tax_amount = 0 OR (tax_amount > 0 AND tax_treatment IS NOT NULL AND tax_treatment = 'TAXABLE')),
    CONSTRAINT ck_invoice_lines_taxable_amount CHECK (taxable_amount = gross - discount_amount),
    CONSTRAINT ck_invoice_lines_total CHECK (total = taxable_amount + tax_amount)
);
CREATE INDEX ix_invoice_lines_tax_rate ON invoice_lines (organization_id, tax_rate_id);

CREATE TABLE invoice_line_taxes (
    organization_id UUID           NOT NULL,
    invoice_line_id UUID           NOT NULL,
    tax_type        VARCHAR(10)    NOT NULL,
    percentage      NUMERIC(6, 3)  NOT NULL,
    taxable_amount  NUMERIC(14, 2) NOT NULL,
    tax_amount      NUMERIC(14, 2) NOT NULL,
    CONSTRAINT pk_invoice_line_taxes PRIMARY KEY (invoice_line_id, tax_type),
    CONSTRAINT fk_invoice_line_taxes_line FOREIGN KEY (organization_id, invoice_line_id)
        REFERENCES invoice_lines (organization_id, id),
    CONSTRAINT ck_invoice_line_taxes_type CHECK (tax_type IN ('CGST', 'SGST', 'UTGST', 'IGST')),
    CONSTRAINT ck_invoice_line_taxes_percentage CHECK (percentage > 0 AND percentage <= 100),
    CONSTRAINT ck_invoice_line_taxes_amount CHECK (tax_amount = round(taxable_amount * percentage / 100, 2))
);

REVOKE DELETE ON tax_rates, tax_rate_components FROM finguard_app;
REVOKE UPDATE ON tax_rate_components FROM finguard_app;
