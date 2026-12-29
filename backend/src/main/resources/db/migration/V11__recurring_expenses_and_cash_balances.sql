-- What a cash forecast needs to know: costs that come back, and how much cash there was on a day.

CREATE TABLE recurring_expenses (
    id              UUID           NOT NULL,
    organization_id UUID           NOT NULL,
    category_id     UUID           NOT NULL,
    vendor_id       UUID,
    description     VARCHAR(200)   NOT NULL,
    -- What each bill is expected to be, including any GST. The bills themselves can differ.
    amount          NUMERIC(14, 2) NOT NULL,
    frequency       VARCHAR(10)    NOT NULL,
    -- The other due dates are counted from this one. The 31st becomes the last day of a shorter month.
    first_due_on    DATE           NOT NULL,
    -- The last day on which it can be due. A date before the first one cancels the schedule.
    ends_on         DATE,
    version         BIGINT         NOT NULL,
    created_by      UUID           NOT NULL,
    created_at      TIMESTAMPTZ    NOT NULL,
    updated_at      TIMESTAMPTZ    NOT NULL,
    CONSTRAINT pk_recurring_expenses PRIMARY KEY (id),
    CONSTRAINT uq_recurring_expenses_organization_id UNIQUE (organization_id, id),
    CONSTRAINT fk_recurring_expenses_category FOREIGN KEY (organization_id, category_id)
        REFERENCES expense_categories (organization_id, id),
    CONSTRAINT fk_recurring_expenses_vendor FOREIGN KEY (organization_id, vendor_id)
        REFERENCES contacts (organization_id, id),
    CONSTRAINT fk_recurring_expenses_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT ck_recurring_expenses_description_not_blank CHECK (btrim(description) <> ''),
    CONSTRAINT ck_recurring_expenses_amount CHECK (amount > 0),
    CONSTRAINT ck_recurring_expenses_frequency CHECK (frequency IN ('MONTHLY', 'QUARTERLY', 'YEARLY'))
);
CREATE INDEX ix_recurring_expenses_category ON recurring_expenses (organization_id, category_id);
CREATE INDEX ix_recurring_expenses_vendor ON recurring_expenses (organization_id, vendor_id);

REVOKE DELETE ON recurring_expenses FROM finguard_app;

-- An expense can be the bill of one recurring expense for one month. The month is stored as its first day, so
-- the link stays correct when the day on which it is due changes.
ALTER TABLE expenses
    ADD COLUMN recurring_expense_id UUID,
    ADD COLUMN recurring_period     DATE,
    ADD CONSTRAINT fk_expenses_recurring_expense FOREIGN KEY (organization_id, recurring_expense_id)
        REFERENCES recurring_expenses (organization_id, id),
    ADD CONSTRAINT ck_expenses_recurring_complete CHECK (num_nonnulls(recurring_expense_id, recurring_period) IN (0, 2)),
    ADD CONSTRAINT ck_expenses_recurring_period CHECK (extract(day FROM recurring_period) = 1);

-- One bill per month, so a forecast never counts a bill and its schedule together. A void one does not count.
CREATE UNIQUE INDEX uq_expenses_recurring_period ON expenses (recurring_expense_id, recurring_period)
    WHERE voided_at IS NULL;

-- As in V8, except that the link of a paid expense can change. It says what the expense belongs to, and changes
-- no amount, date or payment.
CREATE OR REPLACE FUNCTION keep_settled_expense() RETURNS trigger LANGUAGE plpgsql SET search_path = '' AS $$
DECLARE
    always_free CONSTANT text[] := ARRAY ['version', 'updated_at'];
    free_when_paid CONSTANT text[] := always_free || ARRAY ['recurring_expense_id', 'recurring_period'];
BEGIN
    IF (OLD.voided_at IS NOT NULL AND to_jsonb(NEW) - always_free <> to_jsonb(OLD) - always_free)
        OR (to_jsonb(NEW) - free_when_paid <> to_jsonb(OLD) - free_when_paid AND EXISTS (
            SELECT 1 FROM public.expense_payments p WHERE p.expense_id = OLD.id AND p.reversed_at IS NULL)) THEN
        RAISE EXCEPTION 'Paid and void expenses cannot be changed' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END $$;

-- The one entered last counts. A mistake is corrected by entering another, so the history stays complete.
CREATE TABLE cash_balance_snapshots (
    id              UUID           NOT NULL,
    organization_id UUID           NOT NULL,
    -- At the end of this day in India.
    balance_on      DATE           NOT NULL,
    -- Below zero for an overdraft.
    amount          NUMERIC(14, 2) NOT NULL,
    entered_by      UUID           NOT NULL,
    entered_at      TIMESTAMPTZ    NOT NULL,
    CONSTRAINT pk_cash_balance_snapshots PRIMARY KEY (id),
    CONSTRAINT fk_cash_balance_snapshots_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
    CONSTRAINT fk_cash_balance_snapshots_entered_by FOREIGN KEY (entered_by) REFERENCES users (id)
);
CREATE INDEX ix_cash_balance_snapshots_newest ON cash_balance_snapshots (organization_id, id DESC);

REVOKE UPDATE, DELETE ON cash_balance_snapshots FROM finguard_app;
