-- Bills and other costs, and the payments that settle them.

CREATE TABLE expense_categories (
    id              UUID        NOT NULL,
    organization_id UUID        NOT NULL,
    name            VARCHAR(50) NOT NULL,
    -- Archived, not deleted, because expenses refer to them.
    archived_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_expense_categories PRIMARY KEY (id),
    CONSTRAINT uq_expense_categories_organization_id UNIQUE (organization_id, id),
    CONSTRAINT fk_expense_categories_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
    CONSTRAINT ck_expense_categories_name_not_blank CHECK (btrim(name) <> '')
);
CREATE UNIQUE INDEX uq_expense_categories_name ON expense_categories (organization_id, lower(name));

-- New businesses get the same list from DefaultCategories.java. This is for those that already exist.
INSERT INTO expense_categories (id, organization_id, name, created_at)
SELECT uuidv7(), o.id, c.name, now()
FROM organizations o
CROSS JOIN (VALUES ('Bank charges'), ('Marketing'), ('Office supplies'), ('Other'), ('Professional fees'), ('Rent'),
    ('Repairs and maintenance'), ('Salaries'), ('Stock and materials'), ('Transport and delivery'), ('Travel'),
    ('Utilities')) AS c (name);

CREATE TABLE expenses (
    id              UUID           NOT NULL,
    organization_id UUID           NOT NULL,
    category_id     UUID           NOT NULL,
    -- Small costs often have no vendor.
    vendor_id       UUID,
    description     VARCHAR(200)   NOT NULL,
    -- The whole amount, including any GST.
    amount          NUMERIC(14, 2) NOT NULL,
    expense_date    DATE           NOT NULL,
    due_date        DATE           NOT NULL,
    voided_at       TIMESTAMPTZ,
    voided_by       UUID,
    void_reason     VARCHAR(500),
    -- Chosen by the browser once per form, so sending the form twice records one expense.
    idempotency_key UUID           NOT NULL,
    request_hash    CHAR(64)       NOT NULL,
    version         BIGINT         NOT NULL,
    created_by      UUID           NOT NULL,
    created_at      TIMESTAMPTZ    NOT NULL,
    updated_at      TIMESTAMPTZ    NOT NULL,
    CONSTRAINT pk_expenses PRIMARY KEY (id),
    CONSTRAINT uq_expenses_organization_id UNIQUE (organization_id, id),
    CONSTRAINT uq_expenses_idempotency_key UNIQUE (organization_id, idempotency_key),
    CONSTRAINT fk_expenses_category FOREIGN KEY (organization_id, category_id)
        REFERENCES expense_categories (organization_id, id),
    CONSTRAINT fk_expenses_vendor FOREIGN KEY (organization_id, vendor_id) REFERENCES contacts (organization_id, id),
    CONSTRAINT fk_expenses_voided_by FOREIGN KEY (voided_by) REFERENCES users (id),
    CONSTRAINT fk_expenses_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT ck_expenses_description_not_blank CHECK (btrim(description) <> ''),
    CONSTRAINT ck_expenses_amount CHECK (amount > 0),
    CONSTRAINT ck_expenses_dates CHECK (due_date >= expense_date),
    CONSTRAINT ck_expenses_void_complete CHECK (num_nonnulls(voided_at, voided_by, void_reason) IN (0, 3)),
    CONSTRAINT ck_expenses_void_reason_not_blank CHECK (btrim(void_reason) <> '')
);
CREATE INDEX ix_expenses_newest ON expenses (organization_id, expense_date DESC, id DESC);
CREATE INDEX ix_expenses_category ON expenses (organization_id, category_id);
CREATE INDEX ix_expenses_vendor ON expenses (organization_id, vendor_id);

-- Always the full amount. Reopening the expense fills in the reversal, and paying it again adds a new row.
CREATE TABLE expense_payments (
    id              UUID           NOT NULL,
    organization_id UUID           NOT NULL,
    expense_id      UUID           NOT NULL,
    amount          NUMERIC(14, 2) NOT NULL,
    paid_on         DATE           NOT NULL,
    method          VARCHAR(20)    NOT NULL,
    reference       VARCHAR(100),
    recorded_by     UUID           NOT NULL,
    recorded_at     TIMESTAMPTZ    NOT NULL,
    reversed_at     TIMESTAMPTZ,
    reversed_by     UUID,
    reversal_reason VARCHAR(500),
    CONSTRAINT pk_expense_payments PRIMARY KEY (id),
    CONSTRAINT fk_expense_payments_expense FOREIGN KEY (organization_id, expense_id)
        REFERENCES expenses (organization_id, id),
    CONSTRAINT fk_expense_payments_recorded_by FOREIGN KEY (recorded_by) REFERENCES users (id),
    CONSTRAINT fk_expense_payments_reversed_by FOREIGN KEY (reversed_by) REFERENCES users (id),
    CONSTRAINT ck_expense_payments_amount CHECK (amount > 0),
    CONSTRAINT ck_expense_payments_method
        CHECK (method IN ('CASH', 'UPI', 'BANK_TRANSFER', 'CHEQUE', 'CARD', 'OTHER')),
    CONSTRAINT ck_expense_payments_reference_not_blank CHECK (btrim(reference) <> ''),
    CONSTRAINT ck_expense_payments_reversal_complete
        CHECK (num_nonnulls(reversed_at, reversed_by, reversal_reason) IN (0, 3)),
    CONSTRAINT ck_expense_payments_reversal_reason_not_blank CHECK (btrim(reversal_reason) <> '')
);
CREATE INDEX ix_expense_payments_expense ON expense_payments (organization_id, expense_id);
CREATE UNIQUE INDEX uq_expense_payments_one_active ON expense_payments (expense_id) WHERE reversed_at IS NULL;

REVOKE DELETE ON expense_categories, expenses, expense_payments FROM finguard_app;

-- As for issued invoices, these triggers stop mistakes in later code.
CREATE FUNCTION keep_settled_expense() RETURNS trigger LANGUAGE plpgsql SET search_path = '' AS $$
DECLARE
    other_columns CONSTANT text[] := ARRAY ['version', 'updated_at'];
BEGIN
    IF to_jsonb(NEW) - other_columns <> to_jsonb(OLD) - other_columns AND (OLD.voided_at IS NOT NULL OR EXISTS (
            SELECT 1 FROM public.expense_payments p WHERE p.expense_id = OLD.id AND p.reversed_at IS NULL)) THEN
        RAISE EXCEPTION 'Paid and void expenses cannot be changed' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER tr_expenses_keep_settled BEFORE UPDATE ON expenses
    FOR EACH ROW EXECUTE FUNCTION keep_settled_expense();

CREATE FUNCTION check_expense_payment() RETURNS trigger LANGUAGE plpgsql SET search_path = '' AS $$
DECLARE
    reversal_columns CONSTANT text[] := ARRAY ['reversed_at', 'reversed_by', 'reversal_reason'];
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NOT EXISTS (SELECT 1 FROM public.expenses e
                WHERE e.id = NEW.expense_id AND e.amount = NEW.amount AND e.voided_at IS NULL) THEN
            RAISE EXCEPTION 'A payment must be the full amount of an expense that is not void'
                USING ERRCODE = 'integrity_constraint_violation';
        END IF;
    ELSIF OLD.reversed_at IS NOT NULL OR to_jsonb(NEW) - reversal_columns <> to_jsonb(OLD) - reversal_columns THEN
        RAISE EXCEPTION 'Expense payments can only be reversed, once' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER tr_expense_payments_check BEFORE INSERT OR UPDATE ON expense_payments
    FOR EACH ROW EXECUTE FUNCTION check_expense_payment();
