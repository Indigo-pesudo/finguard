-- Alerts about unusual or overdue items. They only point at records and never change them.

-- One row per business. Locking it means that one business is never checked twice at once.
CREATE TABLE alert_settings (
    organization_id         UUID           NOT NULL,
    -- Large expense: this many times the usual amount of its category, with enough earlier expenses to know it.
    large_multiple          NUMERIC(5, 2)  NOT NULL DEFAULT 2,
    large_min_history       INTEGER        NOT NULL DEFAULT 8,
    -- Spending increase: above the usual month by this percentage, and by at least this amount.
    increase_percentage     NUMERIC(5, 2)  NOT NULL DEFAULT 50,
    increase_min_amount     NUMERIC(14, 2) NOT NULL DEFAULT 5000,
    -- Repeated delay: this many of the last paid invoices, each more than this many days late.
    delay_min_late          INTEGER        NOT NULL DEFAULT 3,
    delay_invoices          INTEGER        NOT NULL DEFAULT 5,
    delay_days              INTEGER        NOT NULL DEFAULT 7,
    -- Possible duplicate: same vendor and amount, at most this many days apart.
    duplicate_days          INTEGER        NOT NULL DEFAULT 3,
    last_checked_at         TIMESTAMPTZ,
    CONSTRAINT pk_alert_settings PRIMARY KEY (organization_id),
    CONSTRAINT fk_alert_settings_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
    CONSTRAINT ck_alert_settings_large CHECK (large_multiple > 1 AND large_min_history BETWEEN 3 AND 100),
    CONSTRAINT ck_alert_settings_increase CHECK (increase_percentage > 0 AND increase_min_amount >= 0),
    CONSTRAINT ck_alert_settings_delay CHECK (
        delay_min_late BETWEEN 1 AND delay_invoices AND delay_invoices <= 20 AND delay_days BETWEEN 0 AND 365),
    CONSTRAINT ck_alert_settings_duplicate CHECK (duplicate_days BETWEEN 0 AND 31)
);

-- New businesses get their row from AlertSettings.java. This is for those that already exist.
INSERT INTO alert_settings (organization_id) SELECT id FROM organizations;

CREATE TABLE anomaly_alerts (
    id              UUID         NOT NULL,
    organization_id UUID         NOT NULL,
    rule            VARCHAR(30)  NOT NULL,
    -- What the alert is about, so that checking again finds the same alert instead of adding another.
    fingerprint     VARCHAR(200) NOT NULL,
    -- The record to open. It can be in one of several tables, so there is no foreign key.
    record_type     VARCHAR(20)  NOT NULL,
    record_id       UUID         NOT NULL,
    -- The date of the expense, month, due date or payment that caused it.
    happened_on     DATE         NOT NULL,
    -- The figures and names behind the alert, including what the amount was compared with.
    evidence        JSONB        NOT NULL,
    status          VARCHAR(10)  NOT NULL,
    raised_at       TIMESTAMPTZ  NOT NULL,
    resolved_at     TIMESTAMPTZ,
    dismissed_at    TIMESTAMPTZ,
    dismissed_by    UUID,
    CONSTRAINT pk_anomaly_alerts PRIMARY KEY (id),
    CONSTRAINT uq_anomaly_alerts_fingerprint UNIQUE (organization_id, fingerprint),
    CONSTRAINT fk_anomaly_alerts_organization FOREIGN KEY (organization_id) REFERENCES organizations (id),
    CONSTRAINT fk_anomaly_alerts_dismissed_by FOREIGN KEY (dismissed_by) REFERENCES users (id),
    CONSTRAINT ck_anomaly_alerts_rule CHECK (rule IN
        ('LARGE_EXPENSE', 'SPENDING_INCREASE', 'OVERDUE_INVOICE', 'REPEATED_DELAY', 'POSSIBLE_DUPLICATE')),
    CONSTRAINT ck_anomaly_alerts_record_type CHECK (record_type IN
        ('EXPENSE', 'EXPENSE_CATEGORY', 'INVOICE', 'CONTACT')),
    CONSTRAINT ck_anomaly_alerts_status CHECK (status IN ('OPEN', 'DISMISSED', 'RESOLVED')),
    CONSTRAINT ck_anomaly_alerts_resolved CHECK ((status = 'RESOLVED') = (resolved_at IS NOT NULL)),
    CONSTRAINT ck_anomaly_alerts_dismissed CHECK (
        num_nonnulls(dismissed_at, dismissed_by) = CASE WHEN status = 'DISMISSED' THEN 2 ELSE 0 END)
);
CREATE INDEX ix_anomaly_alerts_newest ON anomaly_alerts (organization_id, status, raised_at DESC, id DESC);

REVOKE DELETE ON alert_settings, anomaly_alerts FROM finguard_app;
