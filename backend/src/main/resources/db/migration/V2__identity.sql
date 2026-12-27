-- Users, login sessions and login rate limiting. None of these belongs to a business.

CREATE TABLE users (
    id            UUID         NOT NULL,
    email         VARCHAR(254) NOT NULL,
    display_name  VARCHAR(100) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uq_users_email UNIQUE (email),
    -- The application stores emails in lower case, so one address cannot register twice.
    CONSTRAINT ck_users_email_lower_case CHECK (email = lower(email)),
    CONSTRAINT ck_users_display_name_not_blank CHECK (btrim(display_name) <> '')
);

-- Counts recent attempts. The key is a hash, so no email or network address is stored.
CREATE TABLE rate_limits (
    key_hash          CHAR(64)    NOT NULL,
    window_started_at TIMESTAMPTZ NOT NULL,
    attempts          INTEGER     NOT NULL,
    CONSTRAINT pk_rate_limits PRIMARY KEY (key_hash)
);
CREATE INDEX ix_rate_limits_window_started_at ON rate_limits (window_started_at);

-- Copied from Spring Session JDBC 4.2.0 (schema-postgresql.sql).
CREATE TABLE spring_session (
    primary_id            CHAR(36) NOT NULL,
    session_id            CHAR(36) NOT NULL,
    creation_time         BIGINT   NOT NULL,
    last_access_time      BIGINT   NOT NULL,
    max_inactive_interval INT      NOT NULL,
    expiry_time           BIGINT   NOT NULL,
    principal_name        VARCHAR(100),
    CONSTRAINT spring_session_pk PRIMARY KEY (primary_id)
);
CREATE UNIQUE INDEX spring_session_ix1 ON spring_session (session_id);
CREATE INDEX spring_session_ix2 ON spring_session (expiry_time);
CREATE INDEX spring_session_ix3 ON spring_session (principal_name);

CREATE TABLE spring_session_attributes (
    session_primary_id CHAR(36)     NOT NULL,
    attribute_name     VARCHAR(200) NOT NULL,
    attribute_bytes    BYTEA        NOT NULL,
    CONSTRAINT spring_session_attributes_pk PRIMARY KEY (session_primary_id, attribute_name),
    CONSTRAINT spring_session_attributes_fk FOREIGN KEY (session_primary_id)
        REFERENCES spring_session (primary_id) ON DELETE CASCADE
);
