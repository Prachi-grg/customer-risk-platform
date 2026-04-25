CREATE TYPE customer_status AS ENUM (
    'ONBOARDING',
    'ACTIVE',
    'UNDER_REVIEW',
    'SUSPENDED',
    'CLOSED'
);

CREATE TABLE customers (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email       VARCHAR(255) NOT NULL UNIQUE,
    status      customer_status NOT NULL DEFAULT 'ONBOARDING',
    risk_score  INTEGER NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_customers_status ON customers(status);
CREATE INDEX idx_customers_email  ON customers(email);

CREATE TABLE risk_events (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id     VARCHAR(255) NOT NULL UNIQUE,
    customer_id  UUID NOT NULL REFERENCES customers(id),
    event_type   VARCHAR(100) NOT NULL,
    payload      JSONB NOT NULL DEFAULT '{}',
    processed    BOOLEAN NOT NULL DEFAULT FALSE,
    timestamp    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_risk_events_customer_id ON risk_events(customer_id);
CREATE INDEX idx_risk_events_event_id    ON risk_events(event_id);
CREATE INDEX idx_risk_events_timestamp   ON risk_events(timestamp);

CREATE TABLE risk_rules (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name       VARCHAR(255) NOT NULL UNIQUE,
    rule_type  VARCHAR(100) NOT NULL,
    threshold  DECIMAL(15, 2) NOT NULL,
    window_minutes INTEGER,
    action     VARCHAR(100) NOT NULL,
    enabled    BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE audit_log (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id   UUID NOT NULL REFERENCES customers(id),
    from_status   customer_status,
    to_status     customer_status NOT NULL,
    triggered_by  VARCHAR(255) NOT NULL,
    risk_score_at_transition INTEGER,
    timestamp     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_audit_log_customer_id ON audit_log(customer_id);
CREATE INDEX idx_audit_log_timestamp   ON audit_log(timestamp);

INSERT INTO risk_rules (name, rule_type, threshold, window_minutes, action) VALUES
    ('velocity-check',        'VELOCITY',       10,     60,   'FLAG_REVIEW'),
    ('high-amount-threshold', 'AMOUNT',         5000,   NULL, 'FLAG_REVIEW'),
    ('critical-amount',       'AMOUNT',         50000,  NULL, 'FLAG_SUSPEND'),
    ('geo-anomaly',           'GEO_ANOMALY',    1,      NULL, 'FLAG_REVIEW');
