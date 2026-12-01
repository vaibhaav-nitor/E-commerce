import { check } from 'k6';
import http from 'k6/http';
import { BASE_URL, options as buildOptions, pause, productIds } from './lib/common.js';

export const options = buildOptions(300);

export function setup() {
  return { ids: productIds() };
}

export default function (data) {
  const id = data.ids[Math.floor(Math.random() * data.ids.length)];
  const response = http.get(`${BASE_URL}/api/v1/products/${id}`, { tags: { name: 'product-details' } });
  check(response, {
    'details is 200': (r) => r.status === 200,
    'correct product returned': (r) => r.json('id') === id,
  });
  pause();
}
