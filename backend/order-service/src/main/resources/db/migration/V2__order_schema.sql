CREATE TABLE carts (
    id         uuid PRIMARY KEY,
    user_id    uuid        NOT NULL UNIQUE,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE cart_items (
    id           uuid PRIMARY KEY,
    cart_id      uuid           NOT NULL REFERENCES carts (id) ON DELETE CASCADE,
    product_id   uuid           NOT NULL,
    sku          varchar(64)    NOT NULL,
    product_name varchar(300)   NOT NULL,
    unit_price   numeric(12, 2) NOT NULL CHECK (unit_price > 0),
    quantity     integer        NOT NULL CHECK (quantity > 0),
    image_url    varchar(500),
    created_at   timestamptz    NOT NULL
);
CREATE UNIQUE INDEX ux_cart_items_sku ON cart_items (cart_id, sku);

CREATE TABLE inventory (
    sku               varchar(64) PRIMARY KEY,
    quantity_on_hand  integer     NOT NULL,
    quantity_reserved integer     NOT NULL DEFAULT 0,
    updated_at        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_inventory_counts
        CHECK (quantity_reserved >= 0 AND quantity_on_hand >= quantity_reserved)
);

CREATE TABLE orders (
    id                 uuid PRIMARY KEY,
    order_number       varchar(32)    NOT NULL UNIQUE,
    user_id            uuid           NOT NULL,
    status             varchar(20)    NOT NULL CHECK (status IN
        ('CREATED', 'PENDING_PAYMENT', 'CONFIRMED', 'PROCESSING', 'SHIPPED', 'DELIVERED', 'CANCELLED')),
    subtotal           numeric(12, 2) NOT NULL,
    shipping_fee       numeric(12, 2) NOT NULL,
    total              numeric(12, 2) NOT NULL CHECK (total > 0),
    currency           varchar(3)     NOT NULL,
    ship_recipient     varchar(160)   NOT NULL,
    ship_line1         varchar(160)   NOT NULL,
    ship_line2         varchar(160),
    ship_city          varchar(80)    NOT NULL,
    ship_state         varchar(80),
    ship_postal_code   varchar(20)    NOT NULL,
    ship_country       varchar(2)     NOT NULL,
    ship_phone         varchar(20),
    payment_id         uuid,
    cancellation_reason varchar(200),
    version            bigint         NOT NULL DEFAULT 0,
    created_at         timestamptz    NOT NULL,
    updated_at         timestamptz    NOT NULL
);
CREATE INDEX idx_orders_user_created ON orders (user_id, created_at DESC);
CREATE INDEX idx_orders_status_created ON orders (status, created_at);

CREATE TABLE order_items (
    id           uuid PRIMARY KEY,
    order_id     uuid           NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    product_id   uuid           NOT NULL,
    -- Snapshots: later catalogue changes must not alter past orders.
    sku          varchar(64)    NOT NULL,
    product_name varchar(300)   NOT NULL,
    unit_price   numeric(12, 2) NOT NULL,
    quantity     integer        NOT NULL CHECK (quantity > 0),
    line_total   numeric(12, 2) NOT NULL,
    line_number  integer        NOT NULL
);
CREATE INDEX idx_order_items_order ON order_items (order_id);

CREATE TABLE order_status_history (
    id          uuid PRIMARY KEY,
    order_id    uuid        NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    from_status varchar(20),
    to_status   varchar(20) NOT NULL,
    reason      varchar(200),
    changed_by  varchar(80) NOT NULL,
    sequence    integer     NOT NULL,
    created_at  timestamptz NOT NULL
);
CREATE UNIQUE INDEX ux_history_order_sequence ON order_status_history (order_id, sequence);

CREATE TABLE inventory_reservations (
    id         uuid PRIMARY KEY,
    order_id   uuid        NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    sku        varchar(64) NOT NULL REFERENCES inventory (sku),
    quantity   integer     NOT NULL CHECK (quantity > 0),
    status     varchar(20) NOT NULL CHECK (status IN ('RESERVED', 'COMMITTED', 'RELEASED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_reservation_order_sku ON inventory_reservations (order_id, sku);
CREATE INDEX idx_reservations_sku ON inventory_reservations (sku, status);
