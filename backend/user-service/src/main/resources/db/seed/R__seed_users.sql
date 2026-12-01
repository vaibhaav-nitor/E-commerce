-- LOCAL TEST DATA ONLY. Passwords come from SEED_USER_PASSWORD / SEED_ADMIN_PASSWORD.
-- Repeatable and idempotent: existing rows are left untouched.
CREATE EXTENSION IF NOT EXISTS pgcrypto;

INSERT INTO users (id, email, password_hash, first_name, last_name, phone, status, created_at, updated_at)
VALUES
 ('00000000-0000-0000-0000-000000000001', 'admin@example.com',
  crypt('${seedAdminPassword}', gen_salt('bf', 10)), 'Store', 'Admin', '+15550000001', 'ACTIVE', now(), now()),
 ('00000000-0000-0000-0000-0000000000a1', 'alice@example.com',
  crypt('${seedUserPassword}', gen_salt('bf', 10)), 'Alice', 'Anderson', '+15550000101', 'ACTIVE', now(), now()),
 ('00000000-0000-0000-0000-0000000000a2', 'bob@example.com',
  crypt('${seedUserPassword}', gen_salt('bf', 10)), 'Bob', 'Brown', '+15550000102', 'ACTIVE', now(), now()),
 ('00000000-0000-0000-0000-0000000000a3', 'carol@example.com',
  crypt('${seedUserPassword}', gen_salt('bf', 10)), 'Carol', 'Clark', '+15550000103', 'ACTIVE', now(), now())
ON CONFLICT DO NOTHING;

INSERT INTO user_roles (user_id, role) VALUES
 ('00000000-0000-0000-0000-000000000001', 'ADMIN'),
 ('00000000-0000-0000-0000-0000000000a1', 'CUSTOMER'),
 ('00000000-0000-0000-0000-0000000000a2', 'CUSTOMER'),
 ('00000000-0000-0000-0000-0000000000a3', 'CUSTOMER')
ON CONFLICT DO NOTHING;

INSERT INTO user_preferences (user_id)
SELECT id FROM users
ON CONFLICT DO NOTHING;

INSERT INTO addresses (id, user_id, label, recipient, line1, city, state, postal_code, country, phone,
                       is_default, created_at, updated_at)
VALUES
 ('00000000-0000-0000-0000-0000000ad001', '00000000-0000-0000-0000-0000000000a1', 'Home', 'Alice Anderson',
  '1 Test Street', 'Springfield', 'IL', '62701', 'US', '+15550000101', true, now(), now()),
 ('00000000-0000-0000-0000-0000000ad002', '00000000-0000-0000-0000-0000000000a2', 'Home', 'Bob Brown',
  '2 Sample Avenue', 'Portland', 'OR', '97201', 'US', '+15550000102', true, now(), now())
ON CONFLICT DO NOTHING;
