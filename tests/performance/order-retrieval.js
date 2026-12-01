import { check } from 'k6';
import http from 'k6/http';
import { BASE_URL, authHeaders, login, options as buildOptions, pause } from './lib/common.js';

export const options = buildOptions(500);

// Uses the seeded customer, who has order history.
export function setup() {
  return {
    token: login(__ENV.CUSTOMER_EMAIL || 'alice@example.com', __ENV.CUSTOMER_PASSWORD || 'Customer123!'),
  };
}

export default function (data) {
  const list = http.get(`${BASE_URL}/api/v1/orders?size=10`,
    Object.assign(authHeaders(data.token), { tags: { name: 'order-list' } }));
  check(list, { 'list is 200': (r) => r.status === 200, 'has orders': (r) => r.json('items').length > 0 });

  const items = list.json('items');
  const order = items[Math.floor(Math.random() * items.length)];
  const detail = http.get(`${BASE_URL}/api/v1/orders/${order.id}`,
    Object.assign(authHeaders(data.token), { tags: { name: 'order-detail' } }));
  check(detail, { 'detail is 200': (r) => r.status === 200 });
  pause();
}
