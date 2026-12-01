// Black-box helpers: everything goes through the API gateway, as a real client would.
import assert from 'node:assert/strict';
import { execFile } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';

export const BASE_URL = process.env.API_URL ?? 'http://localhost:8080';
export const REPO_ROOT = fileURLToPath(new URL('../../', import.meta.url));
export const ADMIN = {
  email: 'admin@example.com',
  password: process.env.SEED_ADMIN_PASSWORD ?? 'Admin123!',
};
export const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

export async function api(method, path, { token, body, headers = {}, rawBody } = {}) {
  const response = await fetch(`${BASE_URL}${path}`, {
    method,
    headers: {
      ...(body !== undefined || rawBody !== undefined ? { 'Content-Type': 'application/json' } : {}),
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...headers,
    },
    body: rawBody ?? (body === undefined ? undefined : JSON.stringify(body)),
    signal: AbortSignal.timeout(40_000),
  });
  const text = await response.text();
  let json = null;
  try {
    json = text ? JSON.parse(text) : null;
  } catch {
    json = { raw: text };
  }
  return { status: response.status, body: json, headers: response.headers };
}

/** Performs a request and asserts its status, returning the body. */
export async function expectStatus(expected, method, path, options) {
  const response = await api(method, path, options);
  assert.equal(response.status, expected,
    `${method} ${path} -> ${response.status} ${JSON.stringify(response.body)}`);
  return response.body;
}

export async function waitFor(description, probe, { timeoutMs = 60_000, intervalMs = 500 } = {}) {
  const deadline = Date.now() + timeoutMs;
  let last;
  while (Date.now() < deadline) {
    try {
      const result = await probe();
      if (result) return result;
      last = 'condition not yet true';
    } catch (error) {
      last = error.message;
    }
    await sleep(intervalMs);
  }
  throw new Error(`Timed out after ${timeoutMs} ms waiting for ${description}: ${last}`);
}

export async function login(email, password) {
  // The login route has a deliberately strict rate limit, so back off on 429.
  const response = await waitFor('login not rate limited', async () => {
    const attempt = await api('POST', '/api/v1/auth/login', { body: { email, password } });
    return attempt.status === 429 ? null : attempt;
  });
  assert.equal(response.status, 200, JSON.stringify(response.body));
  return response.body.accessToken;
}

export async function registerCustomer() {
  const email = `system-${randomUUID()}@example.com`;
  const password = 'Passw0rd!test';
  const user = await expectStatus(201, 'POST', '/api/v1/users', {
    body: { email, password, firstName: 'System', lastName: 'Tester' },
  });
  return { id: user.id, email, password, token: await login(email, password) };
}

export const adminToken = () => login(ADMIN.email, ADMIN.password);

/** A fresh published product with known stock, so tests never depend on each other's data. */
export async function createStockedProduct(admin, stock, price = 30) {
  const sku = `SYS-${randomUUID().slice(0, 8).toUpperCase()}`;
  const [category] = await expectStatus(200, 'GET', '/api/v1/categories');
  const product = await expectStatus(201, 'POST', '/api/v1/products', {
    token: admin,
    body: {
      name: `System test product ${sku}`,
      description: 'Created by the system tests',
      categoryId: category.id,
      variants: [{ sku, name: 'Standard', price }],
    },
  });
  await expectStatus(200, 'PATCH', `/api/v1/products/${product.id}/publish`, { token: admin });
  // The ProductCreated event creates the inventory row asynchronously.
  await waitFor(`inventory record for ${sku}`, async () =>
    (await api('GET', `/api/v1/inventory/${sku}`)).status === 200);
  await expectStatus(200, 'PUT', `/api/v1/inventory/${sku}`, { token: admin, body: { quantityOnHand: stock } });
  return { id: product.id, sku, price };
}

export const shippingAddress = {
  recipient: 'System Tester', line1: '1 Test Street', city: 'Springfield', postalCode: '62701', country: 'US',
};

export const addToCart = (token, sku, quantity = 1) =>
  api('POST', '/api/v1/cart/items', { token, body: { sku, quantity } });

export const checkout = (token, simulation = 'SUCCESS', key = randomUUID()) =>
  api('POST', '/api/v1/checkout', {
    token,
    headers: { 'Idempotency-Key': key },
    body: { shippingAddress, paymentSimulation: simulation },
  });

export async function placeOrder(token, sku, simulation = 'SUCCESS', quantity = 1) {
  const added = await addToCart(token, sku, quantity);
  assert.equal(added.status, 201, JSON.stringify(added.body));
  const result = await checkout(token, simulation);
  assert.equal(result.status, 201, JSON.stringify(result.body));
  return result.body;
}

export const awaitOrderStatus = (token, orderId, status, options) =>
  waitFor(`order ${orderId} to be ${status}`, async () => {
    const order = await expectStatus(200, 'GET', `/api/v1/orders/${orderId}`, { token });
    return order.status === status ? order : null;
  }, options);

export const stockOf = (sku) => expectStatus(200, 'GET', `/api/v1/inventory/${sku}`);

export async function paymentFor(token, orderId) {
  const page = await expectStatus(200, 'GET', `/api/v1/payments?orderId=${orderId}`, { token });
  return page.items[0] ?? null;
}

export async function compose(...args) {
  const { stdout } = await promisify(execFile)('docker', ['compose', ...args],
    { cwd: REPO_ROOT, maxBuffer: 32 * 1024 * 1024, timeout: 240_000 });
  return stdout;
}

export const serviceHealthy = (service, timeoutMs = 180_000) =>
  waitFor(`${service} to be healthy`, async () => {
    const output = await compose('ps', '--format', 'json', service);
    const rows = output.trim().startsWith('[')
      ? JSON.parse(output)
      : output.trim().split('\n').filter(Boolean).map((line) => JSON.parse(line));
    return rows.length > 0 && rows.every((row) => row.Health === 'healthy');
  }, { timeoutMs, intervalMs: 2000 });
