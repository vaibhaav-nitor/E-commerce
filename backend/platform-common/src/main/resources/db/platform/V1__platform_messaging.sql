-- Transactional outbox and consumer de-duplication. Applied to every service database.
CREATE TABLE outbox_events (
    seq          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id     uuid         NOT NULL UNIQUE,
    event_type   varchar(80)  NOT NULL,
    topic        varchar(120) NOT NULL,
    message_key  varchar(120) NOT NULL,
    body         text         NOT NULL,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    published_at timestamptz,
    locked_until timestamptz,
    attempts     integer      NOT NULL DEFAULT 0,
    last_error   varchar(500)
);
CREATE INDEX idx_outbox_unpublished ON outbox_events (seq) WHERE published_at IS NULL;

CREATE TABLE processed_events (
    event_id       uuid         NOT NULL,
    consumer_group varchar(100) NOT NULL,
    processed_at   timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (event_id, consumer_group)
);
