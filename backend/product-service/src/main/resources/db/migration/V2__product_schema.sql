CREATE TABLE categories (
    id          uuid PRIMARY KEY,
    name        varchar(100) NOT NULL,
    slug        varchar(120) NOT NULL,
    description varchar(500),
    parent_id   uuid REFERENCES categories (id),
    created_at  timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_categories_name ON categories (lower(name));
CREATE UNIQUE INDEX ux_categories_slug ON categories (slug);

CREATE TABLE brands (
    id          uuid PRIMARY KEY,
    name        varchar(100) NOT NULL,
    slug        varchar(120) NOT NULL,
    description varchar(500),
    created_at  timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_brands_name ON brands (lower(name));
CREATE UNIQUE INDEX ux_brands_slug ON brands (slug);

CREATE TABLE products (
    id             uuid PRIMARY KEY,
    name           varchar(160)  NOT NULL,
    slug           varchar(200)  NOT NULL UNIQUE,
    description    varchar(4000) NOT NULL,
    specifications jsonb         NOT NULL DEFAULT '{}'::jsonb,
    category_id    uuid          NOT NULL REFERENCES categories (id),
    brand_id       uuid          REFERENCES brands (id),
    status         varchar(20)   NOT NULL CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    -- Lowest current price of the active variants; maintained by the service for filtering.
    min_price      numeric(12, 2),
    version        bigint        NOT NULL DEFAULT 0,
    created_at     timestamptz   NOT NULL,
    updated_at     timestamptz   NOT NULL
);
CREATE INDEX idx_products_status_category ON products (status, category_id);
CREATE INDEX idx_products_brand ON products (brand_id);
CREATE INDEX idx_products_min_price ON products (min_price);
CREATE INDEX idx_products_name ON products (lower(name));

CREATE TABLE product_variants (
    id         uuid PRIMARY KEY,
    product_id uuid         NOT NULL REFERENCES products (id) ON DELETE CASCADE,
    sku        varchar(64)  NOT NULL,
    name       varchar(120) NOT NULL,
    attributes jsonb        NOT NULL DEFAULT '{}'::jsonb,
    active     boolean      NOT NULL DEFAULT true,
    position   integer      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX ux_variants_sku ON product_variants (sku);
CREATE INDEX idx_variants_product ON product_variants (product_id);

CREATE TABLE product_prices (
    id         uuid PRIMARY KEY,
    variant_id uuid           NOT NULL REFERENCES product_variants (id) ON DELETE CASCADE,
    amount     numeric(12, 2) NOT NULL CHECK (amount > 0),
    currency   varchar(3)     NOT NULL,
    valid_from timestamptz    NOT NULL,
    valid_to   timestamptz
);
CREATE INDEX idx_prices_variant ON product_prices (variant_id, valid_from DESC);
CREATE UNIQUE INDEX ux_prices_one_current ON product_prices (variant_id) WHERE valid_to IS NULL;

CREATE TABLE product_images (
    id         uuid PRIMARY KEY,
    product_id uuid         NOT NULL REFERENCES products (id) ON DELETE CASCADE,
    url        varchar(500) NOT NULL,
    alt_text   varchar(200),
    sort_order integer      NOT NULL DEFAULT 0
);
CREATE INDEX idx_images_product ON product_images (product_id, sort_order);
