// Failure injection: stops and restarts services (Docker Compose by default, or Kubernetes when
// K8S_CONTEXT and K8S_NAMESPACE are set; see platform.mjs).
// DISRUPTIVE. Never point this at an environment other people are using.
import assert from 'node:assert/strict';
import { after, before, describe, test } from 'node:test';
import {
  addToCart, adminToken, api, awaitOrderStatus, checkout, createStockedProduct, expectStatus,
  placeOrder, registerCustomer, sleep, stockOf, waitFor,
} from './lib.mjs';
import { platform } from './platform.mjs';

describe(`resilience (${platform.name})`, { timeout: 1_800_000, concurrency: false }, () => {
  let admin;
  let product;
  let customer;

  before(async () => {
    admin = await adminToken();
    product = await createStockedProduct(admin, 100);
    customer = await registerCustomer();
  });

  // Whatever happens, leave the stack running.
  after(async () => {
    await platform.startAll();
  });

  const recover = (...services) => platform.start(...services);

  test('Kafka outage: checkout succeeds and the saga completes after recovery', async () => {
    await platform.stop('kafka');
    let order;
    try {
      order = await placeOrder(customer.token, product.sku);
      assert.equal(order.status, 'PENDING_PAYMENT');
      await sleep(5000);
      const waiting = await expectStatus(200, 'GET', `/api/v1/orders/${order.id}`, { token: customer.token });
      assert.equal(waiting.status, 'PENDING_PAYMENT');
    } finally {
      await recover('kafka');
    }
    await awaitOrderStatus(customer.token, order.id, 'CONFIRMED', { timeoutMs: 120_000 });
  });

  test('payment-service down: the order waits and completes when it returns', async () => {
    await platform.stop('payment-service');
    let order;
    try {
      order = await placeOrder(customer.token, product.sku);
      await sleep(3000);
      assert.equal((await stockOf(product.sku)).quantityReserved, 1);
    } finally {
      await recover('payment-service');
    }
    await awaitOrderStatus(customer.token, order.id, 'CONFIRMED', { timeoutMs: 120_000 });
  });

  test('order-service restart mid-saga: the payment result is not lost', async () => {
    await platform.stop('payment-service');
    let order;
    try {
      order = await placeOrder(customer.token, product.sku, 'FAILURE');
      // Give the outbox time to publish, then take the orchestrator away.
      await sleep(3000);
      await platform.stop('order-service');
      await recover('payment-service');
      await sleep(5000);
    } finally {
      await recover('payment-service', 'order-service');
    }
    await awaitOrderStatus(customer.token, order.id, 'CANCELLED', { timeoutMs: 120_000 });
    assert.equal((await stockOf(product.sku)).quantityReserved, 0);
  });

  test('product-service down: checkout fails cleanly and can be retried', async () => {
    const shopper = await registerCustomer();
    assert.equal((await addToCart(shopper.token, product.sku)).status, 201);
    await platform.stop('product-service');
    try {
      const failed = await checkout(shopper.token, 'SUCCESS', 'resilience-retry-key');
      assert.equal(failed.status, 503, JSON.stringify(failed.body));
      assert.equal(failed.body.code, 'PRODUCT_SERVICE_UNAVAILABLE');
      const listing = await api('GET', '/api/v1/products');
      assert.equal(listing.status, 503, JSON.stringify(listing.body));
    } finally {
      await recover('product-service');
    }
    const retried = await waitFor('checkout to succeed', async () => {
      const result = await checkout(shopper.token, 'SUCCESS', 'resilience-retry-key');
      return result.status === 201 ? result : null;
    });
    await awaitOrderStatus(shopper.token, retried.body.id, 'CONFIRMED');
  });

  test('database outage: requests fail with 503 and recover without restarts', async () => {
    await platform.stop('postgres');
    try {
      const cart = await api('GET', '/api/v1/cart', { token: customer.token });
      assert.equal(cart.status, 503, JSON.stringify(cart.body));
      // On Kubernetes the pod may already be unready, so the gateway answers for it.
      const expected = platform.name === 'kubernetes'
        ? ['DATABASE_UNAVAILABLE', 'SERVICE_UNAVAILABLE'] : ['DATABASE_UNAVAILABLE'];
      assert.ok(expected.includes(cart.body.code), cart.body.code);
      assert.ok(cart.body.correlationId);
    } finally {
      await recover('postgres');
    }
    await waitFor('order-service to serve requests again',
      async () => (await api('GET', '/api/v1/cart', { token: customer.token })).status === 200,
      { timeoutMs: 120_000 });
    const order = await placeOrder(customer.token, product.sku);
    await awaitOrderStatus(customer.token, order.id, 'CONFIRMED', { timeoutMs: 120_000 });
  });

  test('Redis outage: the catalogue and gateway keep serving', async () => {
    await platform.stop('redis');
    try {
      const listing = await api('GET', '/api/v1/products?size=1');
      assert.equal(listing.status, 200, JSON.stringify(listing.body));
      const detail = await api('GET', `/api/v1/products/${product.id}`);
      assert.equal(detail.status, 200, JSON.stringify(detail.body));
    } finally {
      await recover('redis');
    }
  });

  test('data and sessions survive recreating every container', async () => {
    const order = await placeOrder(customer.token, product.sku);
    await awaitOrderStatus(customer.token, order.id, 'CONFIRMED');
    const stock = await stockOf(product.sku);

    await platform.recreateAll();

    // The same token still works because the signing key is persisted.
    const reloaded = await waitFor('order to be readable', async () => {
      const response = await api('GET', `/api/v1/orders/${order.id}`, { token: customer.token });
      return response.status === 200 ? response.body : null;
    });
    assert.equal(reloaded.status, 'CONFIRMED');
    assert.equal((await stockOf(product.sku)).quantityOnHand, stock.quantityOnHand);

    const next = await placeOrder(customer.token, product.sku);
    await awaitOrderStatus(customer.token, next.id, 'CONFIRMED', { timeoutMs: 120_000 });
  });
});
