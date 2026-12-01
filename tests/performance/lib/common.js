// Shared k6 helpers. Tune with -e VUS=20 -e DURATION=1m -e BASE_URL=http://...
import { check, fail, sleep } from 'k6';
import http from 'k6/http';

export const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const ADMIN_EMAIL = __ENV.ADMIN_EMAIL || 'admin@example.com';
const ADMIN_PASSWORD = __ENV.ADMIN_PASSWORD || 'Admin123!';
const USER_PASSWORD = 'Passw0rd!load';
const JSON_HEADERS = { 'Content-Type': 'application/json' };

export function options(p95Millis) {
  return {
    vus: Number(__ENV.VUS || 5),
    duration: __ENV.DURATION || '30s',
    thresholds: {
      http_req_failed: ['rate<0.01'],
      checks: ['rate>0.99'],
      http_req_duration: [`p(95)<${__ENV.P95_MS || p95Millis}`],
    },
  };
}

export function pause() {
  sleep(Number(__ENV.THINK_SECONDS || 0.5));
}

export function authHeaders(token, extra) {
  return { headers: Object.assign({ Authorization: `Bearer ${token}` }, JSON_HEADERS, extra || {}) };
}

export function login(email, password) {
  const response = http.post(`${BASE_URL}/api/v1/auth/login`, JSON.stringify({ email, password }),
    { headers: JSON_HEADERS, tags: { name: 'login' } });
  if (!check(response, { 'login is 200': (r) => r.status === 200 })) {
    fail(`login failed: ${response.status} ${response.body}`);
  }
  return response.json('accessToken');
}

export function registerUser(prefix) {
  const email = `${prefix}-${Date.now()}-${Math.floor(Math.random() * 1e9)}@example.com`;
  const response = http.post(`${BASE_URL}/api/v1/users`,
    JSON.stringify({ email, password: USER_PASSWORD, firstName: 'Load', lastName: 'Test' }),
    { headers: JSON_HEADERS, tags: { name: 'register' } });
  if (response.status !== 201) {
    fail(`registration failed: ${response.status} ${response.body}`);
  }
  return { email, password: USER_PASSWORD };
}

/** Makes sure long runs cannot exhaust the stock they buy. */
export function ensureStock(sku, quantity) {
  const token = login(ADMIN_EMAIL, ADMIN_PASSWORD);
  const response = http.put(`${BASE_URL}/api/v1/inventory/${sku}`, JSON.stringify({ quantityOnHand: quantity }),
    authHeaders(token));
  if (response.status !== 200) {
    fail(`could not stock ${sku}: ${response.status} ${response.body}`);
  }
}

export function productIds() {
  const response = http.get(`${BASE_URL}/api/v1/products?size=50`);
  if (response.status !== 200) {
    fail(`cannot list products: ${response.status}`);
  }
  return response.json('items').map((item) => item.id);
}
