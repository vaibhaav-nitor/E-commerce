-- LOCAL TEST DATA ONLY. Matches the sample orders in order-service seed data.
INSERT INTO payments (id, order_id, user_id, amount, currency, status, simulation, gateway_reference,
                      failure_reason, created_at, updated_at)
VALUES
 ('80000000-0000-0000-0000-000000000001', '70000000-0000-0000-0000-000000000001',
  '00000000-0000-0000-0000-0000000000a1', 89.99, 'USD', 'CAPTURED', 'SUCCESS', 'mock_seed_0001', NULL,
  now() - interval '10 days', now() - interval '9 days'),
 ('80000000-0000-0000-0000-000000000002', '70000000-0000-0000-0000-000000000002',
  '00000000-0000-0000-0000-0000000000a1', 17.50, 'USD', 'FAILED', 'FAILURE', 'mock_seed_0002',
  'PAYMENT_DECLINED', now() - interval '5 days', now() - interval '5 days'),
 ('80000000-0000-0000-0000-000000000003', '70000000-0000-0000-0000-000000000003',
  '00000000-0000-0000-0000-0000000000a2', 79.90, 'USD', 'AUTHORIZED', 'SUCCESS', 'mock_seed_0003', NULL,
  now() - interval '1 day', now() - interval '1 day')
ON CONFLICT DO NOTHING;

INSERT INTO payment_attempts (id, payment_id, attempt_number, operation, outcome, detail)
VALUES
 ('81000000-0000-0000-0000-000000000001', '80000000-0000-0000-0000-000000000001', 1, 'AUTHORIZE', 'APPROVED',
  'Seed data'),
 ('81000000-0000-0000-0000-000000000002', '80000000-0000-0000-0000-000000000002', 1, 'AUTHORIZE', 'DECLINED',
  'Seed data'),
 ('81000000-0000-0000-0000-000000000003', '80000000-0000-0000-0000-000000000003', 1, 'AUTHORIZE', 'APPROVED',
  'Seed data')
ON CONFLICT DO NOTHING;
