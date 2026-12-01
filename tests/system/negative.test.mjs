// Business and security failure scenarios against a running stack.
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { before, describe, test } from 'node:test';
import {
  addToCart, adminToken, api, awaitOrderStatus, checkout, compose, createStockedProduct, expectStatus,
  paymentFor, placeOrder, registerCustomer, sleep, stockOf, waitFor,
} from './lib.mjs';

describe('negative scenarios', { timeout: 300_000 }, () => {
  let admin;
  let product;

  before(async () => {
    admin = await adminToken();
    product = await createStockedProduct(admin, 50);
  });

  test('product unavailable', async () => {
    const { token } = await registerCustomer();
    const unavailable = await addToCart(token, 'BOOK-ARCHIVED-001');
    assert.equal(unavailable.status, 422);
    assert.equal(unavailable.body.code, 'PRODUCT_UNAVAILABLE');

    // Archived between add-to-cart and checkout.
    const retiring = await createStockedProduct(admin, 5);
    assert.equal((await addToCart(token, retiring.sku)).status, 201);
    await expectStatus(204, 'DELETE', `/api/v1/products/${retiring.id}`, { token: admin });
    const rejected = await checkout(token);
    assert.equal(rejected.status, 422, JSON.stringify(rejected.body));
    assert.equal(rejected.body.code, 'PRODUCT_UNAVAILABLE');
    assert.equal((await stockOf(retiring.sku)).quantityReserved, 0);
  });

  test('insufficient inventory', async () => {
    const { token } = await registerCustomer();
    const soldOut = await addToCart(token, 'HOME-SOLDOUT-001');
    assert.equal(soldOut.status, 409);
    assert.equal(soldOut.body.code, 'INSUFFICIENT_STOCK');
  });

  test('the last unit is sold only once', async () => {
    const scarce = await createStockedProduct(admin, 1);
    const shoppers = [];
    for (let i = 0; i < 5; i++) {
      const shopper = await registerCustomer();
      assert.equal((await addToCart(shopper.token, scarce.sku)).status, 201);
      shoppers.push(shopper);
    }

    const results = await Promise.all(shoppers.map((s) => checkout(s.token)));

    assert.deepEqual(results.map((r) => r.status).sort(), [201, 409, 409, 409, 409]);
    await waitFor('stock to be committed', async () => {
      const stock = await stockOf(scarce.sku);
      return stock.quantityOnHand === 0 && stock.quantityReserved === 0;
    });
  });

  test('duplicate checkout returns the original order', async () => {
    const { token } = await registerCustomer();
    await addToCart(token, product.sku);
    const key = randomUUID();

    const first = await checkout(token, 'SUCCESS', key);
    const second = await checkout(token, 'SUCCESS', key);

    assert.equal(first.status, 201);
    assert.equal(second.status, 200);
    assert.equal(second.headers.get('idempotent-replayed'), 'true');
    assert.equal(second.body.id, first.body.id);
    assert.equal((await expectStatus(200, 'GET', '/api/v1/orders', { token })).totalElements, 1);
  });

  test('payment gateway timeout is retried and then compensated', async () => {
    const { token } = await registerCustomer();
    const before = await stockOf(product.sku);

    const order = await placeOrder(token, product.sku, 'TIMEOUT');
    const cancelled = await awaitOrderStatus(token, order.id, 'CANCELLED');

    assert.equal(cancelled.cancellationReason, 'GATEWAY_TIMEOUT');
    const payment = await paymentFor(token, order.id);
    const attempts = await expectStatus(200, 'GET', `/api/v1/payments/${payment.id}/attempts`, { token: admin });
    assert.deepEqual(attempts.map((a) => a.outcome), ['TIMEOUT', 'TIMEOUT', 'TIMEOUT']);
    assert.equal((await stockOf(product.sku)).available, before.available);
  });

  test('duplicate gateway callbacks confirm the order once', async () => {
    const { token } = await registerCustomer();

    const order = await placeOrder(token, product.sku, 'DUPLICATE_CALLBACK');
    const confirmed = await awaitOrderStatus(token, order.id, 'CONFIRMED');

    assert.equal(confirmed.history.filter((h) => h.toStatus === 'CONFIRMED').length, 1);
  });

  test('a pending payment is resolved by the callback simulator, ignoring repeats', async () => {
    const { token } = await registerCustomer();
    const order = await placeOrder(token, product.sku, 'PENDING');
    const payment = await waitFor('pending payment', async () => {
      const current = await paymentFor(token, order.id);
      return current?.status === 'PENDING' ? current : null;
    });

    const result = await expectStatus(200, 'POST', `/api/v1/payments/${payment.id}/simulate-callback`,
      { token: admin, body: { outcome: 'SUCCESS', deliveries: 3 } });

    assert.deepEqual(result.deliveries, ['PROCESSED', 'DUPLICATE', 'DUPLICATE']);
    await awaitOrderStatus(token, order.id, 'CONFIRMED');
  });

  test('a replayed Kafka event does not charge or confirm twice', async () => {
    const { token } = await registerCustomer();
    const order = await placeOrder(token, product.sku);
    await awaitOrderStatus(token, order.id, 'CONFIRMED');
    const stockAfterFirst = await stockOf(product.sku);

    // Read the real events back from the broker and publish them again.
    for (const [topic, type] of [['order.events', 'OrderCreated'], ['payment.events', 'PaymentAuthorized']]) {
      const dump = await compose('exec', '-T', 'kafka', 'sh', '-c',
        `/opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic ${topic} `
        + '--from-beginning --timeout-ms 8000 2>/dev/null || true');
      const original = dump.split('\n').find((line) => line.includes(order.id) && line.includes(`"${type}"`));
      assert.ok(original, `${type} not found on ${topic}`);
      const encoded = Buffer.from(original.trim()).toString('base64');
      await compose('exec', '-T', 'kafka', 'sh', '-c',
        `echo ${encoded} | base64 -d | /opt/kafka/bin/kafka-console-producer.sh `
        + `--bootstrap-server localhost:9092 --topic ${topic}`);
    }
    await sleep(5000);

    const after = await expectStatus(200, 'GET', `/api/v1/orders/${order.id}`, { token });
    assert.equal(after.status, 'CONFIRMED');
    assert.equal(after.history.filter((h) => h.toStatus === 'CONFIRMED').length, 1);
    assert.equal((await stockOf(product.sku)).quantityOnHand, stockAfterFirst.quantityOnHand);
    const payments = await expectStatus(200, 'GET', `/api/v1/payments?orderId=${order.id}`, { token });
    assert.equal(payments.totalElements, 1);
  });

  test('invalid JWTs are rejected', async () => {
    const { token } = await registerCustomer();
    const [header, payload, signature] = token.split('.');
    const claims = JSON.parse(Buffer.from(payload, 'base64url'));
    const forged = Buffer.from(JSON.stringify({ ...claims, roles: ['ADMIN'] })).toString('base64url');
    const unsigned = `${Buffer.from('{"alg":"none"}').toString('base64url')}.${forged}.`;

    for (const bad of ['garbage', `${header}.${forged}.${signature}`, unsigned]) {
      const response = await api('GET', '/api/v1/orders', { token: bad });
      assert.equal(response.status, 401, `accepted ${bad.slice(0, 30)}`);
    }
    assert.equal((await api('GET', '/api/v1/orders')).status, 401);
  });

  test('customers cannot use administrator operations', async () => {
    const { token, id } = await registerCustomer();
    const calls = [
      ['GET', '/api/v1/users'],
      ['PUT', `/api/v1/users/${id}/roles`, { roles: ['ADMIN'] }],
      ['POST', '/api/v1/categories', { name: 'Nope' }],
      ['DELETE', `/api/v1/products/${product.id}`],
      ['GET', '/api/v1/inventory'],
      ['PUT', `/api/v1/inventory/${product.sku}`, { quantityOnHand: 9999 }],
      ['GET', '/api/v1/orders?all=true'],
      ['GET', '/api/v1/orders/stats'],
      ['GET', '/api/v1/payments?all=true'],
    ];
    for (const [method, path, body] of calls) {
      const response = await api(method, path, { token, body });
      assert.equal(response.status, 403, `${method} ${path} -> ${response.status}`);
    }
  });

  test('an unsigned webhook is rejected', async () => {
    const response = await api('POST', '/api/v1/payments/webhooks/mock', {
      body: { eventId: 'evt_forged', type: 'payment.authorized', paymentId: randomUUID() },
    });
    assert.equal(response.status, 401);
    assert.equal(response.body.code, 'INVALID_SIGNATURE');
  });
});
