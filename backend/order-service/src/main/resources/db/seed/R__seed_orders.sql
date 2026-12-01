-- LOCAL TEST DATA ONLY. Repeatable and idempotent. SKUs match product-service seed data.
INSERT INTO inventory (sku, quantity_on_hand)
SELECT sku, quantity
FROM (VALUES
    ('ELEC-HEADPHONE-001', 500), ('ELEC-SPEAKER-001', 500), ('ELEC-WATCH-001', 200),
    ('ELEC-KEYBOARD-001', 300), ('BOOK-JAVA-001', 1000), ('BOOK-ARCH-001', 1000), ('BOOK-TEST-001', 1000),
    ('BOOK-COOK-001', 400), ('HOME-LAMP-001', 500), ('HOME-KETTLE-001', 300), ('HOME-PAN-001', 150),
    ('HOME-CHAIR-001', 80), ('CLTH-TSHIRT-001-M', 600), ('CLTH-TSHIRT-001-L', 600),
    ('CLTH-HOODIE-001-M', 250), ('CLTH-HOODIE-001-L', 250), ('CLTH-JACKET-001', 120),
    ('CLTH-CAP-001', 700), ('SPRT-YOGA-001', 400), ('SPRT-DUMBBELL-001', 90), ('SPRT-BOTTLE-001', 800),
    ('SPRT-BALL-001', 350), ('TOYS-BLOCKS-001', 220), ('TOYS-PUZZLE-001', 330), ('TOYS-CHESS-001', 110),
    ('ELEC-LIMITED-001', 1), ('HOME-SOLDOUT-001', 0), ('ELEC-DRAFT-001', 10), ('BOOK-ARCHIVED-001', 5)
) AS stock(sku, quantity)
ON CONFLICT DO NOTHING;

-- Sample history for alice (delivered + cancelled) and bob (confirmed).
INSERT INTO orders (id, order_number, user_id, status, subtotal, shipping_fee, total, currency,
                    ship_recipient, ship_line1, ship_city, ship_state, ship_postal_code, ship_country,
                    payment_id, cancellation_reason, created_at, updated_at)
VALUES
 ('70000000-0000-0000-0000-000000000001', 'ORD-SEED-0001', '00000000-0000-0000-0000-0000000000a1',
  'DELIVERED', 89.99, 0.00, 89.99, 'USD', 'Alice Anderson', '1 Test Street', 'Springfield', 'IL', '62701', 'US',
  '80000000-0000-0000-0000-000000000001', NULL, now() - interval '10 days', now() - interval '7 days'),
 ('70000000-0000-0000-0000-000000000002', 'ORD-SEED-0002', '00000000-0000-0000-0000-0000000000a1',
  'CANCELLED', 12.50, 5.00, 17.50, 'USD', 'Alice Anderson', '1 Test Street', 'Springfield', 'IL', '62701', 'US',
  '80000000-0000-0000-0000-000000000002', 'PAYMENT_DECLINED', now() - interval '5 days',
  now() - interval '5 days'),
 ('70000000-0000-0000-0000-000000000003', 'ORD-SEED-0003', '00000000-0000-0000-0000-0000000000a2',
  'CONFIRMED', 79.90, 0.00, 79.90, 'USD', 'Bob Brown', '2 Sample Avenue', 'Portland', 'OR', '97201', 'US',
  '80000000-0000-0000-0000-000000000003', NULL, now() - interval '1 day', now() - interval '1 day')
ON CONFLICT DO NOTHING;

INSERT INTO order_items (id, order_id, product_id, sku, product_name, unit_price, quantity, line_total,
                         line_number)
VALUES
 ('71000000-0000-0000-0000-000000000001', '70000000-0000-0000-0000-000000000001',
  '10000000-0000-0000-0000-000000000001', 'ELEC-HEADPHONE-001', 'Wireless Headphones', 89.99, 1, 89.99, 1),
 ('71000000-0000-0000-0000-000000000002', '70000000-0000-0000-0000-000000000002',
  '10000000-0000-0000-0000-000000000016', 'CLTH-CAP-001', 'Baseball Cap', 12.50, 1, 12.50, 1),
 ('71000000-0000-0000-0000-000000000003', '70000000-0000-0000-0000-000000000003',
  '10000000-0000-0000-0000-000000000005', 'BOOK-JAVA-001', 'Java in Practice', 39.95, 2, 79.90, 1)
ON CONFLICT DO NOTHING;

INSERT INTO order_status_history (id, order_id, from_status, to_status, reason, changed_by, sequence, created_at)
VALUES
 ('72000000-0000-0000-0000-000000000001', '70000000-0000-0000-0000-000000000001', 'SHIPPED', 'DELIVERED',
  'Seed data', 'seed', 1, now() - interval '7 days'),
 ('72000000-0000-0000-0000-000000000002', '70000000-0000-0000-0000-000000000002', 'PENDING_PAYMENT',
  'CANCELLED', 'PAYMENT_DECLINED', 'seed', 1, now() - interval '5 days'),
 ('72000000-0000-0000-0000-000000000003', '70000000-0000-0000-0000-000000000003', 'PENDING_PAYMENT',
  'CONFIRMED', 'Seed data', 'seed', 1, now() - interval '1 day')
ON CONFLICT DO NOTHING;

-- Stock for the sample orders is already deducted from the figures above.
INSERT INTO inventory_reservations (id, order_id, sku, quantity, status)
VALUES
 ('73000000-0000-0000-0000-000000000001', '70000000-0000-0000-0000-000000000001', 'ELEC-HEADPHONE-001', 1,
  'COMMITTED'),
 ('73000000-0000-0000-0000-000000000002', '70000000-0000-0000-0000-000000000002', 'CLTH-CAP-001', 1,
  'RELEASED'),
 ('73000000-0000-0000-0000-000000000003', '70000000-0000-0000-0000-000000000003', 'BOOK-JAVA-001', 2,
  'COMMITTED')
ON CONFLICT DO NOTHING;
