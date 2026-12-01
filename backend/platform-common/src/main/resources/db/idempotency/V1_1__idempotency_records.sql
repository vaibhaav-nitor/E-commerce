CREATE TABLE idempotency_records (
    scope           varchar(50)  NOT NULL,
    owner_id        uuid         NOT NULL,
    idempotency_key varchar(100) NOT NULL,
    request_hash    varchar(64)  NOT NULL,
    status          varchar(20)  NOT NULL CHECK (status IN ('IN_PROGRESS', 'COMPLETED')),
    claim_token     uuid         NOT NULL,
    locked_until    timestamptz  NOT NULL,
    resource_id     uuid,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (scope, owner_id, idempotency_key)
);
