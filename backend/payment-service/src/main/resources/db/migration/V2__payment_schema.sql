-- No card numbers, CVVs or bank details are stored anywhere in this schema.
CREATE TABLE payments (
    id                uuid PRIMARY KEY,
    -- One payment per order: the primary guard against charging twice.
    order_id          uuid           NOT NULL UNIQUE,
    user_id           uuid           NOT NULL,
    amount            numeric(12, 2) NOT NULL CHECK (amount > 0),
    currency          varchar(3)     NOT NULL,
    status            varchar(20)    NOT NULL CHECK (status IN
        ('INITIATED', 'PENDING', 'AUTHORIZED', 'CAPTURED', 'FAILED', 'VOIDED',
         'PARTIALLY_REFUNDED', 'REFUNDED')),
    simulation        varchar(30)    NOT NULL,
    gateway_reference varchar(80),
    failure_reason    varchar(200),
    refunded_amount   numeric(12, 2) NOT NULL DEFAULT 0,
    version           bigint         NOT NULL DEFAULT 0,
    created_at        timestamptz    NOT NULL,
    updated_at        timestamptz    NOT NULL,
    CONSTRAINT chk_refunded CHECK (refunded_amount >= 0 AND refunded_amount <= amount)
);
CREATE INDEX idx_payments_user_created ON payments (user_id, created_at DESC);
CREATE INDEX idx_payments_status ON payments (status);

CREATE TABLE payment_attempts (
    id             uuid PRIMARY KEY,
    payment_id     uuid        NOT NULL REFERENCES payments (id) ON DELETE CASCADE,
    attempt_number integer     NOT NULL,
    operation      varchar(20) NOT NULL,
    outcome        varchar(20) NOT NULL,
    detail         varchar(200),
    created_at     timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_attempt_number ON payment_attempts (payment_id, attempt_number);

CREATE TABLE refunds (
    id                uuid PRIMARY KEY,
    payment_id        uuid           NOT NULL REFERENCES payments (id) ON DELETE CASCADE,
    amount            numeric(12, 2) NOT NULL CHECK (amount > 0),
    status            varchar(20)    NOT NULL CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED')),
    reason            varchar(200),
    simulation        varchar(30)    NOT NULL,
    gateway_reference varchar(80),
    failure_reason    varchar(200),
    created_at        timestamptz    NOT NULL,
    updated_at        timestamptz    NOT NULL
);
CREATE INDEX idx_refunds_payment ON refunds (payment_id, created_at);

CREATE TABLE payment_webhook_events (
    id                uuid PRIMARY KEY,
    -- Unique: the guard against processing a repeated callback.
    provider_event_id varchar(100) NOT NULL UNIQUE,
    payment_id        uuid         NOT NULL,
    event_type        varchar(40)  NOT NULL,
    result            varchar(20)  NOT NULL,
    payload           text         NOT NULL,
    received_at       timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_webhook_payment ON payment_webhook_events (payment_id);
