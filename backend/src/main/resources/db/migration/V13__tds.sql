-- Tax that a customer deducts before paying (TDS). It settles a part of the invoice, but it is never cash.

CREATE TABLE tds_deductions (
    id              UUID           NOT NULL,
    organization_id UUID           NOT NULL,
    customer_id     UUID           NOT NULL,
    invoice_id      UUID           NOT NULL,
    deducted_on     DATE           NOT NULL,
    amount          NUMERIC(14, 2) NOT NULL,
    -- Entered together with a payment, or by itself. By itself it has its own key against sending a form twice.
    payment_id      UUID,
    idempotency_key UUID,
    request_hash    CHAR(64),
    recorded_by     UUID           NOT NULL,
    recorded_at     TIMESTAMPTZ    NOT NULL,
    reversed_at     TIMESTAMPTZ,
    reversed_by     UUID,
    reversal_reason VARCHAR(500),
    CONSTRAINT pk_tds_deductions PRIMARY KEY (id),
    CONSTRAINT uq_tds_deductions_settlement UNIQUE (organization_id, customer_id, invoice_id, id, amount),
    CONSTRAINT uq_tds_deductions_payment_invoice UNIQUE (payment_id, invoice_id),
    CONSTRAINT uq_tds_deductions_idempotency_key UNIQUE (organization_id, idempotency_key),
    CONSTRAINT fk_tds_deductions_invoice FOREIGN KEY (organization_id, customer_id, invoice_id)
        REFERENCES invoices (organization_id, customer_id, id),
    CONSTRAINT fk_tds_deductions_payment FOREIGN KEY (organization_id, customer_id, payment_id)
        REFERENCES payments (organization_id, customer_id, id),
    -- The payment must pay the same invoice.
    CONSTRAINT fk_tds_deductions_allocation FOREIGN KEY (payment_id, invoice_id)
        REFERENCES payment_allocations (payment_id, invoice_id),
    CONSTRAINT fk_tds_deductions_recorded_by FOREIGN KEY (recorded_by) REFERENCES users (id),
    CONSTRAINT fk_tds_deductions_reversed_by FOREIGN KEY (reversed_by) REFERENCES users (id),
    CONSTRAINT ck_tds_deductions_amount CHECK (amount > 0),
    CONSTRAINT ck_tds_deductions_source CHECK (num_nonnulls(idempotency_key, request_hash)
        = CASE WHEN payment_id IS NULL THEN 2 ELSE 0 END),
    CONSTRAINT ck_tds_deductions_reversal_complete CHECK (
        num_nonnulls(reversed_at, reversed_by, reversal_reason) IN (0, 3)),
    CONSTRAINT ck_tds_deductions_reversal_reason_not_blank CHECK (btrim(reversal_reason) <> '')
);
CREATE INDEX ix_tds_deductions_invoice ON tds_deductions (organization_id, invoice_id);
CREATE INDEX ix_tds_deductions_newest ON tds_deductions (organization_id, deducted_on DESC, id DESC);
REVOKE DELETE ON tds_deductions FROM finguard_app;

ALTER TABLE settlement_adjustments
    ADD COLUMN tds_deduction_id UUID,
    ALTER COLUMN credit_note_id DROP NOT NULL,
    DROP CONSTRAINT ck_settlement_adjustments_kind,
    ADD CONSTRAINT ck_settlement_adjustments_kind CHECK (
        (kind = 'CREDIT_NOTE' AND credit_note_id IS NOT NULL AND tds_deduction_id IS NULL)
        OR (kind = 'TDS' AND tds_deduction_id IS NOT NULL AND credit_note_id IS NULL)),
    ADD CONSTRAINT uq_settlement_adjustments_tds_deduction UNIQUE (tds_deduction_id),
    -- Includes the amount, as for credit notes.
    ADD CONSTRAINT fk_settlement_adjustments_tds_deduction
        FOREIGN KEY (organization_id, customer_id, invoice_id, tds_deduction_id, amount)
        REFERENCES tds_deductions (organization_id, customer_id, invoice_id, id, amount);

-- A deduction can be reversed once. Nothing else about it ever changes.
CREATE FUNCTION keep_tds_deduction() RETURNS trigger LANGUAGE plpgsql SET search_path = '' AS $$
DECLARE
    reversal_columns CONSTANT text[] := ARRAY ['reversed_at', 'reversed_by', 'reversal_reason'];
BEGIN
    IF TG_OP = 'UPDATE' AND OLD.reversed_at IS NULL AND NEW.reversed_at IS NOT NULL
            AND to_jsonb(NEW) - reversal_columns = to_jsonb(OLD) - reversal_columns THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'TDS deductions are permanent' USING ERRCODE = 'integrity_constraint_violation';
END $$;

CREATE TRIGGER tr_tds_deductions_keep BEFORE UPDATE OR DELETE ON tds_deductions
    FOR EACH ROW EXECUTE FUNCTION keep_tds_deduction();

-- Checked at commit, so a deduction always settles its invoice.
CREATE FUNCTION check_tds_deduction_settles() RETURNS trigger LANGUAGE plpgsql SET search_path = '' AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM public.settlement_adjustments a WHERE a.tds_deduction_id = NEW.id) THEN
        RAISE EXCEPTION 'The TDS deduction does not settle its invoice'
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NULL;
END $$;

CREATE CONSTRAINT TRIGGER tr_tds_deductions_settle AFTER INSERT ON tds_deductions
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_tds_deduction_settles();

-- Still the only definition of what is owed. Reversed payments, void credit notes and reversed TDS do not count.
CREATE OR REPLACE VIEW invoice_balances WITH (security_invoker = true) AS
SELECT i.organization_id, i.id AS invoice_id, i.due_date, r.received,
    i.total - r.received - s.credited - s.deducted AS outstanding, s.credited, s.deducted
FROM invoices i
CROSS JOIN LATERAL (
    SELECT COALESCE(sum(a.amount), 0.00) AS received
    FROM payment_allocations a
    WHERE a.organization_id = i.organization_id AND a.invoice_id = i.id
      AND NOT EXISTS (SELECT 1 FROM payment_reversals v WHERE v.payment_id = a.payment_id)
) r
CROSS JOIN LATERAL (
    SELECT COALESCE(sum(a.amount) FILTER (WHERE a.kind = 'CREDIT_NOTE'), 0.00) AS credited,
        COALESCE(sum(a.amount) FILTER (WHERE a.kind = 'TDS'), 0.00) AS deducted
    FROM settlement_adjustments a
    WHERE a.organization_id = i.organization_id AND a.invoice_id = i.id
      AND NOT EXISTS (SELECT 1 FROM credit_notes c WHERE c.id = a.credit_note_id AND c.voided_at IS NOT NULL)
      AND NOT EXISTS (SELECT 1 FROM tds_deductions t WHERE t.id = a.tds_deduction_id AND t.reversed_at IS NOT NULL)
) s
WHERE i.status = 'ISSUED';
