-- LOCAL TEST DATA ONLY. Repeatable and idempotent.
-- Ids are derived from a sequence number so that other services' seed data can refer to them.

INSERT INTO categories (id, name, slug, description)
SELECT ('20000000-0000-0000-0000-' || lpad(n::text, 12, '0'))::uuid, name, slug, description
FROM (VALUES
    (1, 'Electronics', 'electronics', 'Audio, wearables and accessories'),
    (2, 'Books', 'books', 'Technology and lifestyle books'),
    (3, 'Home & Kitchen', 'home-kitchen', 'Everyday home essentials'),
    (4, 'Clothing', 'clothing', 'Casual and outdoor clothing'),
    (5, 'Sports', 'sports', 'Fitness and outdoor gear'),
    (6, 'Toys & Games', 'toys-games', 'Play and puzzles')
) AS c(n, name, slug, description)
ON CONFLICT DO NOTHING;

INSERT INTO brands (id, name, slug)
SELECT ('30000000-0000-0000-0000-' || lpad(n::text, 12, '0'))::uuid, name, slug
FROM (VALUES
    (1, 'Acme Audio', 'acme-audio'),
    (2, 'Paperleaf Press', 'paperleaf-press'),
    (3, 'Hearth & Co', 'hearth-co'),
    (4, 'Northline', 'northline'),
    (5, 'Stride', 'stride'),
    (6, 'Playforge', 'playforge')
) AS b(n, name, slug)
ON CONFLICT DO NOTHING;

-- (sequence, category, brand, name, sku, price, status, description)
CREATE TEMPORARY TABLE seed_product (
    n int, category int, brand int, name text, sku text, price numeric(12, 2), status text, description text
) ON COMMIT DROP;

INSERT INTO seed_product VALUES
 (1, 1, 1, 'Wireless Headphones', 'ELEC-HEADPHONE-001', 89.99, 'PUBLISHED', 'Over-ear wireless headphones with 30 hour battery life.'),
 (2, 1, 1, 'Bluetooth Speaker', 'ELEC-SPEAKER-001', 49.50, 'PUBLISHED', 'Compact water-resistant speaker with deep bass.'),
 (3, 1, 1, 'Smart Watch', 'ELEC-WATCH-001', 199.00, 'PUBLISHED', 'Fitness tracking smart watch with heart-rate monitor.'),
 (4, 1, 4, 'Mechanical Keyboard', 'ELEC-KEYBOARD-001', 74.99, 'PUBLISHED', 'Tenkeyless mechanical keyboard with hot-swap switches.'),
 (5, 2, 2, 'Java in Practice', 'BOOK-JAVA-001', 39.95, 'PUBLISHED', 'A practical guide to modern Java.'),
 (6, 2, 2, 'Microservice Patterns Handbook', 'BOOK-ARCH-001', 44.00, 'PUBLISHED', 'Sagas, outboxes and other distributed patterns.'),
 (7, 2, 2, 'Testing Distributed Systems', 'BOOK-TEST-001', 36.50, 'PUBLISHED', 'Strategies for testing services that fail.'),
 (8, 2, 2, 'Everyday Cooking', 'BOOK-COOK-001', 24.99, 'PUBLISHED', 'Simple recipes for busy weeks.'),
 (9, 3, 3, 'LED Desk Lamp', 'HOME-LAMP-001', 29.99, 'PUBLISHED', 'Dimmable desk lamp with adjustable colour temperature.'),
 (10, 3, 3, 'Electric Kettle', 'HOME-KETTLE-001', 34.50, 'PUBLISHED', 'Stainless steel kettle with automatic shut-off.'),
 (11, 3, 3, 'Non-stick Pan Set', 'HOME-PAN-001', 59.00, 'PUBLISHED', 'Three-piece non-stick pan set.'),
 (12, 3, 3, 'Ergonomic Office Chair', 'HOME-CHAIR-001', 189.00, 'PUBLISHED', 'Adjustable chair with lumbar support.'),
 (13, 4, 4, 'Cotton T-Shirt', 'CLTH-TSHIRT-001-M', 14.99, 'PUBLISHED', 'Soft organic cotton t-shirt.'),
 (14, 4, 4, 'Pullover Hoodie', 'CLTH-HOODIE-001-M', 39.99, 'PUBLISHED', 'Warm fleece-lined hoodie.'),
 (15, 4, 4, 'Rain Jacket', 'CLTH-JACKET-001', 79.00, 'PUBLISHED', 'Lightweight waterproof jacket.'),
 (16, 4, 4, 'Baseball Cap', 'CLTH-CAP-001', 12.50, 'PUBLISHED', 'Adjustable cotton cap.'),
 (17, 5, 5, 'Yoga Mat', 'SPRT-YOGA-001', 22.00, 'PUBLISHED', 'Non-slip 6 mm yoga mat.'),
 (18, 5, 5, 'Dumbbell Set', 'SPRT-DUMBBELL-001', 99.00, 'PUBLISHED', 'Adjustable dumbbell pair up to 20 kg.'),
 (19, 5, 5, 'Insulated Bottle', 'SPRT-BOTTLE-001', 18.75, 'PUBLISHED', 'Keeps drinks cold for 24 hours.'),
 (20, 5, 5, 'Match Football', 'SPRT-BALL-001', 25.00, 'PUBLISHED', 'Size 5 stitched football.'),
 (21, 6, 6, 'Building Blocks Set', 'TOYS-BLOCKS-001', 31.00, 'PUBLISHED', '500-piece creative building set.'),
 (22, 6, 6, '1000-piece Puzzle', 'TOYS-PUZZLE-001', 16.50, 'PUBLISHED', 'Scenic landscape jigsaw puzzle.'),
 (23, 6, 6, 'Wooden Chess Set', 'TOYS-CHESS-001', 42.00, 'PUBLISHED', 'Hand-finished folding chess board.'),
 (24, 1, 4, 'Limited Edition Console', 'ELEC-LIMITED-001', 499.00, 'PUBLISHED', 'Scarce item: seeded with one unit for oversell tests.'),
 (25, 3, 3, 'Sold-out Air Fryer', 'HOME-SOLDOUT-001', 129.00, 'PUBLISHED', 'Seeded with no stock for insufficient-inventory tests.'),
 (26, 1, 1, 'Unreleased Earbuds', 'ELEC-DRAFT-001', 59.00, 'DRAFT', 'Draft product, hidden from customers.'),
 (27, 2, 2, 'Out-of-print Almanac', 'BOOK-ARCHIVED-001', 9.99, 'ARCHIVED', 'Archived product, cannot be purchased.');

INSERT INTO products (id, name, slug, description, specifications, category_id, brand_id, status, min_price,
                      created_at, updated_at)
SELECT ('10000000-0000-0000-0000-' || lpad(s.n::text, 12, '0'))::uuid,
       s.name,
       trim(BOTH '-' FROM regexp_replace(lower(s.name), '[^a-z0-9]+', '-', 'g')),
       s.description,
       jsonb_build_object('warranty', '12 months', 'origin', 'Test data'),
       ('20000000-0000-0000-0000-' || lpad(s.category::text, 12, '0'))::uuid,
       ('30000000-0000-0000-0000-' || lpad(s.brand::text, 12, '0'))::uuid,
       s.status,
       s.price,
       now() - make_interval(hours => 100 - s.n),
       now() - make_interval(hours => 100 - s.n)
FROM seed_product s
ON CONFLICT DO NOTHING;

INSERT INTO product_variants (id, product_id, sku, name, attributes, active, position)
SELECT ('40000000-0000-0000-0000-' || lpad(s.n::text, 12, '0'))::uuid,
       ('10000000-0000-0000-0000-' || lpad(s.n::text, 12, '0'))::uuid,
       s.sku,
       CASE WHEN s.sku LIKE '%-M' THEN 'Medium' ELSE 'Standard' END,
       CASE WHEN s.sku LIKE '%-M' THEN '{"size": "M"}'::jsonb ELSE '{}'::jsonb END,
       true, 0
FROM seed_product s
ON CONFLICT DO NOTHING;

-- Large sizes for the two multi-variant products.
INSERT INTO product_variants (id, product_id, sku, name, attributes, active, position)
VALUES
 ('40000000-0000-0000-0000-000000000113', '10000000-0000-0000-0000-000000000013', 'CLTH-TSHIRT-001-L',
  'Large', '{"size": "L"}', true, 1),
 ('40000000-0000-0000-0000-000000000114', '10000000-0000-0000-0000-000000000014', 'CLTH-HOODIE-001-L',
  'Large', '{"size": "L"}', true, 1)
ON CONFLICT DO NOTHING;

INSERT INTO product_prices (id, variant_id, amount, currency, valid_from)
SELECT ('50000000-0000-0000-0000-' || right(v.id::text, 12))::uuid, v.id, p.min_price, 'USD', p.created_at
FROM product_variants v
JOIN products p ON p.id = v.product_id
WHERE v.id::text LIKE '40000000-%'
  AND NOT EXISTS (SELECT 1 FROM product_prices x WHERE x.variant_id = v.id)
ON CONFLICT DO NOTHING;

INSERT INTO product_images (id, product_id, url, alt_text, sort_order)
SELECT ('60000000-0000-0000-0000-' || lpad(s.n::text, 12, '0'))::uuid,
       ('10000000-0000-0000-0000-' || lpad(s.n::text, 12, '0'))::uuid,
       '/images/products/' || (ARRAY ['electronics', 'books', 'home', 'clothing', 'sports', 'toys'])[s.category]
           || '.svg',
       s.name,
       0
FROM seed_product s
ON CONFLICT DO NOTHING;
