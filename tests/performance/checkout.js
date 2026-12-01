import { check, sleep } from 'k6';
import http from 'k6/http';
import { Trend } from 'k6/metrics';
import {
  BASE_URL, authHeaders, ensureStock, login, options as buildOptions, pause, registerUser,
} from './lib/common.js';

export const options = buildOptions(1500);
const sagaDuration = new Trend('saga_completion_ms', true);
const SKU = 'BOOK-ARCH-001';
const ADDRESS = {
  recipient: 'Load Test', line1: '1 Load Street', city: 'Springfield', postalCode: '62701', country: 'US',
};
let token;

export function setup() {
  ensureStock(SKU, 1000000);
}

export default function () {
  if (!token) {
    const user = registerUser('k6-checkout');
    token = login(user.email, user.password);
  }
  http.post(`${BASE_URL}/api/v1/cart/items`, JSON.stringify({ sku: SKU, quantity: 1 }),
    Object.assign(authHeaders(token), { tags: { name: 'cart-add' } }));

  const started = Date.now();
  const response = http.post(`${BASE_URL}/api/v1/checkout`,
    JSON.stringify({ shippingAddress: ADDRESS, paymentSimulation: __ENV.SIMULATION || 'SUCCESS' }),
    Object.assign(authHeaders(token, { 'Idempotency-Key': `k6-${__VU}-${__ITER}-${started}` }),
      { tags: { name: 'checkout' } }));
  if (!check(response, { 'checkout is 201': (r) => r.status === 201 })) {
    return;
  }

  const orderId = response.json('id');
  let status = 'PENDING_PAYMENT';
  for (let poll = 0; poll < 60 && status === 'PENDING_PAYMENT'; poll++) {
    sleep(0.25);
    status = http.get(`${BASE_URL}/api/v1/orders/${orderId}`,
      Object.assign(authHeaders(token), { tags: { name: 'order-poll' } })).json('status');
  }
  if (check(status, { 'saga completes': (s) => s !== 'PENDING_PAYMENT' })) {
    sagaDuration.add(Date.now() - started);
  }
  pause();
}
