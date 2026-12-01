import { check } from 'k6';
import http from 'k6/http';
import {
  BASE_URL, authHeaders, ensureStock, login, options as buildOptions, pause, registerUser,
} from './lib/common.js';

export const options = buildOptions(800);
const SKU = 'BOOK-TEST-001';
let token; // one account per virtual user

export function setup() {
  ensureStock(SKU, 100000);
}

export default function () {
  if (!token) {
    const user = registerUser('k6-cart');
    token = login(user.email, user.password);
  }
  const added = http.post(`${BASE_URL}/api/v1/cart/items`, JSON.stringify({ sku: SKU, quantity: 1 }),
    Object.assign(authHeaders(token), { tags: { name: 'cart-add' } }));
  check(added, { 'add is 201': (r) => r.status === 201 });
  const itemId = added.json('items.0.id');

  const updated = http.put(`${BASE_URL}/api/v1/cart/items/${itemId}`, JSON.stringify({ quantity: 3 }),
    Object.assign(authHeaders(token), { tags: { name: 'cart-update' } }));
  check(updated, { 'update is 200': (r) => r.status === 200 });

  const view = http.get(`${BASE_URL}/api/v1/cart`, Object.assign(authHeaders(token), { tags: { name: 'cart-view' } }));
  check(view, { 'view shows 3 units': (r) => r.json('itemCount') === 3 });

  const removed = http.del(`${BASE_URL}/api/v1/cart/items/${itemId}`, null,
    Object.assign(authHeaders(token), { tags: { name: 'cart-remove' } }));
  check(removed, { 'remove is 200': (r) => r.status === 200 });
  pause();
}
