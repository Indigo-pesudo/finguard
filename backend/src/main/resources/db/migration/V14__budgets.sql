-- A monthly limit for an expense category. It counts from first_month until the next row of the same category, so a
-- change never rewrites the months before it.
CREATE TABLE budgets (
    organization_id UUID           NOT NULL,
    category_id     UUID           NOT NULL,
    first_month     DATE           NOT NULL,
    -- Null means no limit from this month on.
    amount          NUMERIC(14, 2),
    CONSTRAINT pk_budgets PRIMARY KEY (organization_id, category_id, first_month),
    CONSTRAINT fk_budgets_category FOREIGN KEY (organization_id, category_id)
        REFERENCES expense_categories (organization_id, id),
    CONSTRAINT ck_budgets_first_month CHECK (EXTRACT(DAY FROM first_month) = 1),
    CONSTRAINT ck_budgets_amount CHECK (amount > 0)
);

ALTER TABLE anomaly_alerts
    DROP CONSTRAINT ck_anomaly_alerts_rule,
    ADD CONSTRAINT ck_anomaly_alerts_rule CHECK (rule IN
        ('LARGE_EXPENSE', 'SPENDING_INCREASE', 'OVERDUE_INVOICE', 'REPEATED_DELAY', 'POSSIBLE_DUPLICATE',
         'BUDGET_NEAR', 'BUDGET_OVER'));
