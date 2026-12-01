CREATE TABLE users (
    id            uuid PRIMARY KEY,
    email         varchar(254) NOT NULL,
    -- NULL for accounts that authenticate through an external identity provider.
    password_hash varchar(100),
    first_name    varchar(80)  NOT NULL,
    last_name     varchar(80)  NOT NULL,
    phone         varchar(20),
    status        varchar(20)  NOT NULL CHECK (status IN ('ACTIVE', 'SUSPENDED', 'DEACTIVATED')),
    version       bigint       NOT NULL DEFAULT 0,
    created_at    timestamptz  NOT NULL,
    updated_at    timestamptz  NOT NULL
);
CREATE UNIQUE INDEX ux_users_email ON users (lower(email));
CREATE INDEX idx_users_status ON users (status);

CREATE TABLE user_roles (
    user_id uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role    varchar(30) NOT NULL CHECK (role IN ('CUSTOMER', 'ADMIN')),
    PRIMARY KEY (user_id, role)
);

CREATE TABLE addresses (
    id          uuid PRIMARY KEY,
    user_id     uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    label       varchar(40)  NOT NULL,
    recipient   varchar(160) NOT NULL,
    line1       varchar(160) NOT NULL,
    line2       varchar(160),
    city        varchar(80)  NOT NULL,
    state       varchar(80),
    postal_code varchar(20)  NOT NULL,
    country     varchar(2)   NOT NULL,
    phone       varchar(20),
    is_default  boolean      NOT NULL DEFAULT false,
    created_at  timestamptz  NOT NULL,
    updated_at  timestamptz  NOT NULL
);
CREATE INDEX idx_addresses_user ON addresses (user_id);
CREATE UNIQUE INDEX ux_addresses_one_default ON addresses (user_id) WHERE is_default;

CREATE TABLE user_preferences (
    user_id          uuid PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    language         varchar(10) NOT NULL DEFAULT 'en',
    currency         varchar(3)  NOT NULL DEFAULT 'USD',
    marketing_emails boolean     NOT NULL DEFAULT false,
    updated_at       timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE user_audit_logs (
    id             uuid PRIMARY KEY,
    user_id        uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    actor_id       uuid,
    action         varchar(60)  NOT NULL,
    detail         varchar(500),
    correlation_id varchar(36),
    created_at     timestamptz  NOT NULL
);
CREATE INDEX idx_audit_user_created ON user_audit_logs (user_id, created_at DESC);

-- Local development only: holds the generated JWT signing key so restarts keep tokens valid.
CREATE TABLE signing_keys (
    id          smallint PRIMARY KEY CHECK (id = 1),
    private_key text        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);
