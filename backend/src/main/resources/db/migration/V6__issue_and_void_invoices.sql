-- Issuing gives an invoice its number and its own copy of the seller and customer. After that it is permanent.

-- One counter per business and financial year. Locking its row makes issuing wait, so numbers have no gaps.
CREATE TABLE invoice_sequences (
    organization_id   UUID    NOT NULL,
    -- The year in which it starts: 2026 means April 2026 to March 2027.
    financial_year    INTEGER NOT NULL,
    last_number       INTEGER NOT NULL,
    last_invoice_date DATE    NOT NULL,
    CONSTRAINT pk_invoice_sequences PRIMARY KEY (organization_id, financial_year),
    CONSTRAINT fk_invoice_sequences_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
    -- A fifth digit still fits in the 16 characters that GST rule 46 allows. A sixth does not.
    CONSTRAINT ck_invoice_sequences_last_number CHECK (last_number BETWEEN 0 AND 99999)
);
REVOKE DELETE ON invoice_sequences FROM finguard_app;

ALTER TABLE invoices
    ADD COLUMN document_type       VARCHAR(30),
    ADD COLUMN financial_year      INTEGER,
    ADD COLUMN sequence_number     INTEGER,
    ADD COLUMN invoice_number      VARCHAR(16),
    ADD COLUMN issued_at           TIMESTAMPTZ,
    ADD COLUMN round_off_enabled   BOOLEAN,
    ADD COLUMN seller_legal_name   VARCHAR(200),
    ADD COLUMN seller_address      VARCHAR(500),
    ADD COLUMN seller_state_code   CHAR(2),
    ADD COLUMN seller_gst_status   VARCHAR(20),
    ADD COLUMN seller_gstin        CHAR(15),
    ADD COLUMN customer_name       VARCHAR(200),
    ADD COLUMN customer_address    VARCHAR(500),
    ADD COLUMN customer_state_code CHAR(2),
    ADD COLUMN customer_gstin      CHAR(15),
    ADD COLUMN voided_at           TIMESTAMPTZ,
    ADD COLUMN void_reason         VARCHAR(500),
    DROP CONSTRAINT ck_invoices_status,
    ADD CONSTRAINT ck_invoices_status CHECK (status IN ('DRAFT', 'ISSUED', 'VOID')),
    ADD CONSTRAINT uq_invoices_number UNIQUE (organization_id, invoice_number),
    ADD CONSTRAINT uq_invoices_sequence_number UNIQUE (organization_id, financial_year, sequence_number),
    ADD CONSTRAINT ck_invoices_issued_complete CHECK (
        num_nonnulls(document_type, financial_year, sequence_number, invoice_number, issued_at, round_off_enabled,
            seller_legal_name, seller_address, seller_state_code, seller_gst_status, customer_name,
            customer_state_code) = CASE WHEN status = 'DRAFT' THEN 0 ELSE 12 END),
    ADD CONSTRAINT ck_invoices_draft_has_no_copies CHECK (
        status <> 'DRAFT' OR num_nonnulls(seller_gstin, customer_address, customer_gstin) = 0),
    ADD CONSTRAINT ck_invoices_void_complete CHECK (
        num_nonnulls(voided_at, void_reason) = CASE WHEN status = 'VOID' THEN 2 ELSE 0 END),
    ADD CONSTRAINT ck_invoices_void_reason_not_blank CHECK (btrim(void_reason) <> ''),
    ADD CONSTRAINT ck_invoices_document_type CHECK (
        document_type IN ('TAX_INVOICE', 'BILL_OF_SUPPLY', 'INVOICE_CUM_BILL_OF_SUPPLY', 'INVOICE')),
    ADD CONSTRAINT ck_invoices_seller_gst_status CHECK (
        seller_gst_status IN ('UNREGISTERED', 'REGULAR', 'COMPOSITION')),
    -- The financial year starts on 1 April.
    ADD CONSTRAINT ck_invoices_financial_year CHECK (
        financial_year = EXTRACT(YEAR FROM invoice_date - INTERVAL '3 months')),
    ADD CONSTRAINT ck_invoices_sequence_number CHECK (sequence_number BETWEEN 1 AND 99999),
    ADD CONSTRAINT ck_invoices_number CHECK (invoice_number ~ '^[A-Z0-9]{1,4}/[0-9]{2}-[0-9]{2}/[0-9]{4,5}$');

-- The application never changes an issued invoice. These triggers also stop mistakes in later code.
CREATE FUNCTION keep_issued_invoice() RETURNS trigger LANGUAGE plpgsql SET search_path = '' AS $$
DECLARE
    void_columns CONSTANT text[] := ARRAY ['status', 'voided_at', 'void_reason', 'version', 'updated_at'];
BEGIN
    IF TG_OP = 'UPDATE' AND OLD.status = 'ISSUED' AND NEW.status = 'VOID'
            AND to_jsonb(NEW) - void_columns = to_jsonb(OLD) - void_columns THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'Issued invoices are permanent' USING ERRCODE = 'integrity_constraint_violation';
END $$;

CREATE TRIGGER tr_invoices_keep_issued BEFORE UPDATE OR DELETE ON invoices
    FOR EACH ROW WHEN (OLD.status <> 'DRAFT') EXECUTE FUNCTION keep_issued_invoice();

CREATE FUNCTION keep_issued_invoice_lines() RETURNS trigger LANGUAGE plpgsql SET search_path = '' AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM public.invoices i WHERE i.status <> 'DRAFT'
            AND (TG_OP <> 'INSERT' AND i.id = OLD.invoice_id OR TG_OP <> 'DELETE' AND i.id = NEW.invoice_id)) THEN
        RAISE EXCEPTION 'Lines of issued invoices are permanent' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN COALESCE(NEW, OLD);
END $$;

CREATE TRIGGER tr_invoice_lines_keep_issued BEFORE INSERT OR UPDATE OR DELETE ON invoice_lines
    FOR EACH ROW EXECUTE FUNCTION keep_issued_invoice_lines();

CREATE FUNCTION keep_issued_invoice_line_taxes() RETURNS trigger LANGUAGE plpgsql SET search_path = '' AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM public.invoice_lines l JOIN public.invoices i ON i.id = l.invoice_id
            WHERE i.status <> 'DRAFT'
            AND (TG_OP <> 'INSERT' AND l.id = OLD.invoice_line_id
                OR TG_OP <> 'DELETE' AND l.id = NEW.invoice_line_id)) THEN
        RAISE EXCEPTION 'Taxes of issued invoices are permanent' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN COALESCE(NEW, OLD);
END $$;

CREATE TRIGGER tr_invoice_line_taxes_keep_issued BEFORE INSERT OR UPDATE OR DELETE ON invoice_line_taxes
    FOR EACH ROW EXECUTE FUNCTION keep_issued_invoice_line_taxes();
