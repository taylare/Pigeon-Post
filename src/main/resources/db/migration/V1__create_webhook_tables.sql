-- Receivers registered by client apps.
CREATE TABLE webhook_endpoint (
    id             UUID PRIMARY KEY,
    url            VARCHAR(2048) NOT NULL,
    description    VARCHAR(255),
    signing_secret VARCHAR(128)  NOT NULL,
    -- Comma-separated subscriptions, e.g. "order.created,invoice.*" or "*" for everything
    event_types    VARCHAR(1024) NOT NULL DEFAULT '*',
    active         BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ   NOT NULL
);

-- Events published by client apps. The payload is stored exactly as received.
CREATE TABLE webhook_event (
    id              UUID PRIMARY KEY,
    event_type      VARCHAR(128) NOT NULL,
    payload         TEXT         NOT NULL,
    -- Lets a client safely retry a publish request without creating duplicate events
    idempotency_key VARCHAR(255) UNIQUE,
    created_at      TIMESTAMPTZ  NOT NULL
);

-- One row per (event, endpoint) pair. This table doubles as the work queue.
-- PENDING   : waiting for its next attempt (next_attempt_at)
-- SUCCEEDED : the receiver answered with a 2xx
-- DEAD      : out of attempts, parked for a manual retry (the dead-letter state)
CREATE TABLE webhook_delivery (
    id               UUID PRIMARY KEY,
    event_id         UUID        NOT NULL REFERENCES webhook_event (id) ON DELETE CASCADE,
    endpoint_id      UUID        NOT NULL REFERENCES webhook_endpoint (id) ON DELETE CASCADE,
    status           VARCHAR(16) NOT NULL,
    attempt_count    INT         NOT NULL DEFAULT 0,
    next_attempt_at  TIMESTAMPTZ NOT NULL,
    last_status_code INT,
    last_error       VARCHAR(500),
    created_at       TIMESTAMPTZ NOT NULL,
    updated_at       TIMESTAMPTZ NOT NULL
);

-- Partial index keeps the "what is due?" poll fast however many finished rows pile up
CREATE INDEX idx_delivery_due ON webhook_delivery (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX idx_delivery_endpoint ON webhook_delivery (endpoint_id);
CREATE INDEX idx_delivery_event ON webhook_delivery (event_id);

-- Delivery log: one row per HTTP attempt, successful or not.
CREATE TABLE delivery_attempt (
    id             UUID PRIMARY KEY,
    delivery_id    UUID        NOT NULL REFERENCES webhook_delivery (id) ON DELETE CASCADE,
    attempt_number INT         NOT NULL,
    status_code    INT,
    error          VARCHAR(500),
    duration_ms    BIGINT      NOT NULL,
    attempted_at   TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_attempt_delivery ON delivery_attempt (delivery_id, attempt_number);
