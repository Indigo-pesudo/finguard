-- A credit note lowers what a customer owes on an issued invoice. The invoice itself never changes.

-- The targets for the links below, so a credit note only credits lines of its own invoice.
ALTER TABLE invoice_lines ADD CONSTRAINT uq_invoice_lines_org_invoice_id UNIQUE (organization_id, invoice_id, id);

-- Credit notes have their own numbers. It works like invoice_sequences.
CREATE TABLE credit_note_sequences (
    organization_id   UUID    NOT NULL,
    financial_year    INTEGER NOT NULL,
    last_number       INTEGER NOT NULL,
    last_credit_date  DATE    NOT NULL,
    CONSTRAINT pk_credit_note_sequences PRIMARY KEY (organization_id, financial_year),
    CONSTRAINT fk_credit_note_sequences_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
    CONSTRAINT ck_credit_note_sequences_last_number CHECK (last_number BETWEEN 0 AND 99999)
);
REVOKE DELETE ON credit_note_sequences FROM finguard_app;

CREATE TABLE credit_notes (
    id                  UUID           NOT NULL,
    organization_id     UUID           NOT NULL,
    customer_id         UUID           NOT NULL,
    invoice_id          UUID           NOT NULL,
    credit_date         DATE           NOT NULL,
    financial_year      INTEGER        NOT NULL,
    sequence_number     INTEGER        NOT NULL,
    credit_note_number  VARCHAR(16)    NOT NULL,
    reason              VARCHAR(500)   NOT NULL,
    -- Copies from the invoice, so the credit note is complete by itself.
    invoice_number      VARCHAR(16)    NOT NULL,
    invoice_date        DATE           NOT NULL,
    seller_legal_name   VARCHAR(200)   NOT NULL,
    seller_address      VARCHAR(500)   NOT NULL,
    seller_state_code   CHAR(2)        NOT NULL,
    seller_gst_status   VARCHAR(20)    NOT NULL,
    seller_gstin        CHAR(15),
    customer_name       VARCHAR(200)   NOT NULL,
    customer_address    VARCHAR(500),
    customer_state_code CHAR(2)        NOT NULL,
    customer_gstin      CHAR(15),
    taxable_total       NUMERIC(14, 2) NOT NULL,
    tax_total           NUMERIC(14, 2) NOT NULL,
    round_off_amount    NUMERIC(14, 2) NOT NULL,
    total               NUMERIC(14, 2) NOT NULL,
    -- Chosen by the browser once per form, so sending the form twice issues one credit note.
    idempotency_key     UUID           NOT NULL,
    request_hash        CHAR(64)       NOT NULL,
    issued_by           UUID           NOT NULL,
    issued_at           TIMESTAMPTZ    NOT NULL,
    voided_at           TIMESTAMPTZ,
    voided_by           UUID,
    void_reason         VARCHAR(500),
    CONSTRAINT pk_credit_notes PRIMARY KEY (id),
    CONSTRAINT uq_credit_notes_org_invoice_id UNIQUE (organization_id, invoice_id, id),
    CONSTRAINT uq_credit_notes_settlement UNIQUE (organization_id, customer_id, invoice_id, id, total),
    CONSTRAINT uq_credit_notes_number UNIQUE (organization_id, credit_note_number),
    CONSTRAINT uq_credit_notes_sequence_number UNIQUE (organization_id, financial_year, sequence_number),
    CONSTRAINT uq_credit_notes_idempotency_key UNIQUE (organization_id, idempotency_key),
    CONSTRAINT fk_credit_notes_invoice FOREIGN KEY (organization_id, customer_id, invoice_id)
        REFERENCES invoices (organization_id, customer_id, id),
    CONSTRAINT fk_credit_notes_issued_by FOREIGN KEY (issued_by) REFERENCES users (id),
    CONSTRAINT fk_credit_notes_voided_by FOREIGN KEY (voided_by) REFERENCES users (id),
    CONSTRAINT ck_credit_notes_date CHECK (credit_date >= invoice_date),
    CONSTRAINT ck_credit_notes_financial_year CHECK (
        financial_year = EXTRACT(YEAR FROM credit_date - INTERVAL '3 months')),
    CONSTRAINT ck_credit_notes_sequence_number CHECK (sequence_number BETWEEN 1 AND 99999),
    CONSTRAINT ck_credit_notes_number CHECK (credit_note_number ~ '^(CN|CRN|CDN)/[0-9]{2}-[0-9]{2}/[0-9]{4,5}$'),
    CONSTRAINT ck_credit_notes_reason_not_blank CHECK (btrim(reason) <> ''),
    CONSTRAINT ck_credit_notes_seller_gst_status CHECK (
        seller_gst_status IN ('UNREGISTERED', 'REGULAR', 'COMPOSITION')),
    CONSTRAINT ck_credit_notes_amounts CHECK (taxable_total > 0 AND tax_total >= 0 AND total > 0),
    CONSTRAINT ck_credit_notes_round_off CHECK (abs(round_off_amount) <= 0.50),
    CONSTRAINT ck_credit_notes_total CHECK (total = taxable_total + tax_total + round_off_amount),
    CONSTRAINT ck_credit_notes_void_complete CHECK (num_nonnulls(voided_at, voided_by, void_reason) IN (0, 3)),
    CONSTRAINT ck_credit_notes_void_reason_not_blank CHECK (btrim(void_reason) <> '')
);

CREATE TABLE credit_note_lines (
    id              UUID           NOT NULL,
    organization_id UUID           NOT NULL,
    invoice_id      UUID           NOT NULL,
    credit_note_id  UUID           NOT NULL,
    invoice_line_id UUID           NOT NULL,
    -- The position of the line on the invoice.
    position        INTEGER        NOT NULL,
    description     VARCHAR(500)   NOT NULL,
    hsn_sac         VARCHAR(8),
    tax_rate_name   VARCHAR(50),
    tax_treatment   VARCHAR(20),
    taxable_amount  NUMERIC(14, 2) NOT NULL,
    tax_amount      NUMERIC(14, 2) NOT NULL,
    total           NUMERIC(14, 2) NOT NULL,
    CONSTRAINT pk_credit_note_lines PRIMARY KEY (id),
    CONSTRAINT uq_credit_note_lines_organization_id UNIQUE (organization_id, id),
    CONSTRAINT uq_credit_note_lines_invoice_line UNIQUE (credit_note_id, invoice_line_id),
    CONSTRAINT fk_credit_note_lines_credit_note FOREIGN KEY (organization_id, invoice_id, credit_note_id)
        REFERENCES credit_notes (organization_id, invoice_id, id),
    CONSTRAINT fk_credit_note_lines_invoice_line FOREIGN KEY (organization_id, invoice_id, invoice_line_id)
        REFERENCES invoice_lines (organization_id, invoice_id, id),
    CONSTRAINT ck_credit_note_lines_tax_treatment CHECK (tax_treatment IN ('TAXABLE', 'NIL_RATED', 'EXEMPT')),
    CONSTRAINT ck_credit_note_lines_tax_only_if_taxable CHECK (
        tax_amount = 0 OR (tax_amount > 0 AND tax_treatment IS NOT NULL AND tax_treatment = 'TAXABLE')),
    CONSTRAINT ck_credit_note_lines_taxable_amount CHECK (taxable_amount > 0),
    CONSTRAINT ck_credit_note_lines_total CHECK (total = taxable_amount + tax_amount)
);
CREATE INDEX ix_credit_note_lines_invoice_line ON credit_note_lines (organization_id, invoice_line_id);

-- Not always exactly the percentage: the last credit of a line takes whatever tax is left.
CREATE TABLE credit_note_line_taxes (
    organization_id     UUID           NOT NULL,
    credit_note_line_id UUID           NOT NULL,
    tax_type            VARCHAR(10)    NOT NULL,
    percentage          NUMERIC(6, 3)  NOT NULL,
    tax_amount          NUMERIC(14, 2) NOT NULL,
    CONSTRAINT pk_credit_note_line_taxes PRIMARY KEY (credit_note_line_id, tax_type),
    CONSTRAINT fk_credit_note_line_taxes_line FOREIGN KEY (organization_id, credit_note_line_id)
        REFERENCES credit_note_lines (organization_id, id),
    CONSTRAINT ck_credit_note_line_taxes_type CHECK (tax_type IN ('CGST', 'SGST', 'UTGST', 'IGST')),
    CONSTRAINT ck_credit_note_line_taxes_percentage CHECK (percentage > 0 AND percentage <= 100),
    CONSTRAINT ck_credit_note_line_taxes_amount CHECK (tax_amount >= 0)
);

-- Everything besides cash that settles an invoice. Tax deducted by customers (TDS) could be added here later.
CREATE TABLE settlement_adjustments (
    id              UUID           NOT NULL,
    organization_id UUID           NOT NULL,
    customer_id     UUID           NOT NULL,
    invoice_id      UUID           NOT NULL,
    kind            VARCHAR(20)    NOT NULL,
    credit_note_id  UUID           NOT NULL,
    amount          NUMERIC(14, 2) NOT NULL,
    CONSTRAINT pk_settlement_adjustments PRIMARY KEY (id),
    CONSTRAINT uq_settlement_adjustments_credit_note UNIQUE (credit_note_id),
    CONSTRAINT fk_settlement_adjustments_invoice FOREIGN KEY (organization_id, customer_id, invoice_id)
        REFERENCES invoices (organization_id, customer_id, id),
    -- Includes the amount, so it is always the total of the credit note.
    CONSTRAINT fk_settlement_adjustments_credit_note
        FOREIGN KEY (organization_id, customer_id, invoice_id, credit_note_id, amount)
        REFERENCES credit_notes (organization_id, customer_id, invoice_id, id, total),
    CONSTRAINT ck_settlement_adjustments_kind CHECK (kind = 'CREDIT_NOTE'),
    CONSTRAINT ck_settlement_adjustments_amount CHECK (amount > 0)
);
CREATE INDEX ix_settlement_adjustments_invoice ON settlement_adjustments (organization_id, invoice_id);

REVOKE DELETE ON credit_notes FROM finguard_app;
REVOKE UPDATE, DELETE ON credit_note_lines, credit_note_line_taxes, settlement_adjustments FROM finguard_app;

-- A credit note can be voided once. Nothing else about it ever changes.
CREATE FUNCTION keep_credit_note() RETURNS trigger LANGUAGE plpgsql SET search_path = '' AS $$
DECLARE
    void_columns CONSTANT text[] := ARRAY ['voided_at', 'voided_by', 'void_reason'];
BEGIN
    IF TG_OP = 'UPDATE' AND OLD.voided_at IS NULL AND NEW.voided_at IS NOT NULL
            AND to_jsonb(NEW) - void_columns = to_jsonb(OLD) - void_columns THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'Credit notes are permanent' USING ERRCODE = 'integrity_constraint_violation';
END $$;

CREATE TRIGGER tr_credit_notes_keep BEFORE UPDATE OR DELETE ON credit_notes
    FOR EACH ROW EXECUTE FUNCTION keep_credit_note();

-- Checked at commit: the parts must add up, so nothing can be added to a credit note later or left out of it.
CREATE FUNCTION check_credit_note_adds_up() RETURNS trigger LANGUAGE plpgsql SET search_path = '' AS $$
DECLARE
    note_id uuid;
BEGIN
    IF TG_TABLE_NAME = 'credit_notes' THEN
        note_id := NEW.id;
    ELSIF TG_TABLE_NAME = 'credit_note_lines' THEN
        note_id := NEW.credit_note_id;
    ELSE
        SELECT l.credit_note_id INTO note_id FROM public.credit_note_lines l WHERE l.id = NEW.credit_note_line_id;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM public.credit_notes c WHERE c.id = note_id
                AND (c.taxable_total, c.tax_total) = (
                    SELECT sum(l.taxable_amount), sum(l.tax_amount) FROM public.credit_note_lines l
                    WHERE l.credit_note_id = c.id)
                AND EXISTS (SELECT 1 FROM public.settlement_adjustments a WHERE a.credit_note_id = c.id))
            OR EXISTS (SELECT 1 FROM public.credit_note_lines l WHERE l.credit_note_id = note_id
                AND l.tax_amount <> (SELECT COALESCE(sum(t.tax_amount), 0) FROM public.credit_note_line_taxes t
                    WHERE t.credit_note_line_id = l.id)) THEN
        RAISE EXCEPTION 'The credit note does not add up' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NULL;
END $$;

CREATE CONSTRAINT TRIGGER tr_credit_notes_add_up AFTER INSERT ON credit_notes
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_credit_note_adds_up();
CREATE CONSTRAINT TRIGGER tr_credit_note_lines_add_up AFTER INSERT ON credit_note_lines
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_credit_note_adds_up();
CREATE CONSTRAINT TRIGGER tr_credit_note_line_taxes_add_up AFTER INSERT ON credit_note_line_taxes
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_credit_note_adds_up();

-- Still the only definition of what is owed. Reversed payments and void credit notes do not count.
CREATE OR REPLACE VIEW invoice_balances WITH (security_invoker = true) AS
SELECT i.organization_id, i.id AS invoice_id, i.due_date, r.received, i.total - r.received - s.credited AS outstanding,
    s.credited
FROM invoices i
CROSS JOIN LATERAL (
    SELECT COALESCE(sum(a.amount), 0.00) AS received
    FROM payment_allocations a
    WHERE a.organization_id = i.organization_id AND a.invoice_id = i.id
      AND NOT EXISTS (SELECT 1 FROM payment_reversals v WHERE v.payment_id = a.payment_id)
) r
CROSS JOIN LATERAL (
    SELECT COALESCE(sum(a.amount), 0.00) AS credited
    FROM settlement_adjustments a
    WHERE a.organization_id = i.organization_id AND a.invoice_id = i.id
      AND NOT EXISTS (SELECT 1 FROM credit_notes c WHERE c.id = a.credit_note_id AND c.voided_at IS NOT NULL)
) s
WHERE i.status = 'ISSUED';
