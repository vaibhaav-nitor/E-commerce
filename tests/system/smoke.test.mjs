// Fast end-to-end check of a running stack. Used by CI.
import assert from 'node:assert/strict';
import { before, describe, test } from 'node:test';
import {
  BASE_URL, adminToken, api, awaitOrderStatus, createStockedProduct, expectStatus, paymentFor, placeOrder,
  registerCustomer, stockOf, waitFor,
} from './lib.mjs';

describe('smoke', { timeout: 180_000 }, () => {
  let admin;
  let customer;
  let product;

  before(async () => {
    await waitFor(`gateway at ${BASE_URL}`,
      async () => (await api('GET', '/actuator/health/readiness')).status === 200, { timeoutMs: 120_000 });
    admin = await adminToken();
    customer = await registerCustomer();
    product = await createStockedProduct(admin, 10);
  });

  test('seed data is loaded', async () => {
    const products = await expectStatus(200, 'GET', '/api/v1/products?size=1');
    assert.ok(products.totalElements >= 20, `only ${products.totalElements} products`);
    const categories = await expectStatus(200, 'GET', '/api/v1/categories');
    assert.ok(categories.length >= 5);
    const inventory = await expectStatus(200, 'GET', '/api/v1/inventory?size=1', { token: admin });
    assert.ok(inventory.totalElements >= 10);
  });

  test('a successful payment confirms the order and commits stock', async () => {
    const before = await stockOf(product.sku);

    const order = await placeOrder(customer.token, product.sku, 'SUCCESS', 2);
    assert.equal(order.status, 'PENDING_PAYMENT');
    const confirmed = await awaitOrderStatus(customer.token, order.id, 'CONFIRMED');

    assert.ok(confirmed.paymentId);
    assert.equal((await paymentFor(customer.token, order.id)).status, 'AUTHORIZED');
    const after = await stockOf(product.sku);
    assert.equal(after.quantityOnHand, before.quantityOnHand - 2);
    assert.equal(after.quantityReserved, before.quantityReserved);
  });

  test('a failed payment cancels the order and releases stock', async () => {
    const before = await stockOf(product.sku);

    const order = await placeOrder(customer.token, product.sku, 'FAILURE', 3);
    const cancelled = await awaitOrderStatus(customer.token, order.id, 'CANCELLED');

    assert.equal(cancelled.cancellationReason, 'PAYMENT_DECLINED');
    assert.equal((await paymentFor(customer.token, order.id)).status, 'FAILED');
    const after = await stockOf(product.sku);
    assert.equal(after.quantityOnHand, before.quantityOnHand);
    assert.equal(after.available, before.available);
  });

  test('orders appear in the customer history', async () => {
    const history = await expectStatus(200, 'GET', '/api/v1/orders', { token: customer.token });
    assert.equal(history.totalElements, 2);
  });
});
