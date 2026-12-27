-- Money received from customers. Payments are never edited or deleted. A wrong one is reversed.

-- The target for the link below, so a payment can only pay invoices of its own customer.
ALTER TABLE invoices ADD CONSTRAINT uq_invoices_org_customer_id UNIQUE (organization_id, customer_id, id);

CREATE TABLE payments (
    id              UUID           NOT NULL,
    organization_id UUID           NOT NULL,
    customer_id     UUID           NOT NULL,
    paid_on         DATE           NOT NULL,
    -- Cash actually received. Tax deducted by the customer (TDS) must never be added here.
    amount          NUMERIC(14, 2) NOT NULL,
    method          VARCHAR(20)    NOT NULL,
    reference       VARCHAR(100),
    -- Chosen by the browser once per form, so sending the form twice records one payment.
    idempotency_key UUID           NOT NULL,
    request_hash    CHAR(64)       NOT NULL,
    recorded_by     UUID           NOT NULL,
    recorded_at     TIMESTAMPTZ    NOT NULL,
    CONSTRAINT pk_payments PRIMARY KEY (id),
    CONSTRAINT uq_payments_organization_id UNIQUE (organization_id, id),
    CONSTRAINT uq_payments_org_customer_id UNIQUE (organization_id, customer_id, id),
    CONSTRAINT uq_payments_idempotency_key UNIQUE (organization_id, idempotency_key),
    CONSTRAINT fk_payments_customer FOREIGN KEY (organization_id, customer_id)
        REFERENCES contacts (organization_id, id),
    CONSTRAINT fk_payments_recorded_by FOREIGN KEY (recorded_by) REFERENCES users (id),
    CONSTRAINT ck_payments_amount CHECK (amount > 0),
    CONSTRAINT ck_payments_method CHECK (method IN ('CASH', 'UPI', 'BANK_TRANSFER', 'CHEQUE', 'CARD', 'OTHER')),
    CONSTRAINT ck_payments_reference_not_blank CHECK (btrim(reference) <> '')
);
CREATE INDEX ix_payments_newest ON payments (organization_id, paid_on DESC, id DESC);

-- How a payment is split. Both links share one business and one customer.
CREATE TABLE payment_allocations (
    organization_id UUID           NOT NULL,
    customer_id     UUID           NOT NULL,
    payment_id      UUID           NOT NULL,
    invoice_id      UUID           NOT NULL,
    amount          NUMERIC(14, 2) NOT NULL,
    CONSTRAINT pk_payment_allocations PRIMARY KEY (payment_id, invoice_id),
    CONSTRAINT fk_payment_allocations_payment FOREIGN KEY (organization_id, customer_id, payment_id)
        REFERENCES payments (organization_id, customer_id, id),
    CONSTRAINT fk_payment_allocations_invoice FOREIGN KEY (organization_id, customer_id, invoice_id)
        REFERENCES invoices (organization_id, customer_id, id),
    CONSTRAINT ck_payment_allocations_amount CHECK (amount > 0)
);
CREATE INDEX ix_payment_allocations_invoice ON payment_allocations (organization_id, invoice_id);

CREATE TABLE payment_reversals (
    -- The primary key also means that a payment is reversed at most once.
    payment_id      UUID         NOT NULL,
    organization_id UUID         NOT NULL,
    reason          VARCHAR(500) NOT NULL,
    reversed_by     UUID         NOT NULL,
    reversed_at     TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_payment_reversals PRIMARY KEY (payment_id),
    CONSTRAINT fk_payment_reversals_payment FOREIGN KEY (organization_id, payment_id)
        REFERENCES payments (organization_id, id),
    CONSTRAINT fk_payment_reversals_reversed_by FOREIGN KEY (reversed_by) REFERENCES users (id),
    CONSTRAINT ck_payment_reversals_reason_not_blank CHECK (btrim(reason) <> '')
);

REVOKE UPDATE, DELETE ON payments, payment_allocations, payment_reversals FROM finguard_app;

-- The only definition of what is still owed. Reversed payments do not count.
CREATE VIEW invoice_balances WITH (security_invoker = true) AS
SELECT i.organization_id, i.id AS invoice_id, i.due_date, r.received, i.total - r.received AS outstanding
FROM invoices i
CROSS JOIN LATERAL (
    SELECT COALESCE(sum(a.amount), 0.00) AS received
    FROM payment_allocations a
    WHERE a.organization_id = i.organization_id AND a.invoice_id = i.id
      AND NOT EXISTS (SELECT 1 FROM payment_reversals v WHERE v.payment_id = a.payment_id)
) r
WHERE i.status = 'ISSUED';
