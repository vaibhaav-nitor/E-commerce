import { check } from 'k6';
import http from 'k6/http';
import { BASE_URL, options as buildOptions, pause } from './lib/common.js';

export const options = buildOptions(500);

const QUERIES = ['', '?category=books&sort=price,asc', '?minPrice=20&maxPrice=100', '?page=1&size=10',
  '?q=wireless'];

export default function () {
  const query = QUERIES[Math.floor(Math.random() * QUERIES.length)];
  const response = http.get(`${BASE_URL}/api/v1/products${query}`, { tags: { name: 'product-listing' } });
  check(response, {
    'listing is 200': (r) => r.status === 200,
    'listing has items array': (r) => Array.isArray(r.json('items')),
  });
  pause();
}
