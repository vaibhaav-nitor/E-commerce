import { http } from './client';
import type {
  Address, AddressInput, Brand, Cart, Category, Inventory, Order, OrderStats, OrderStatus, Page, Payment,
  PaymentSimulation, Product, ProductInput, ProductStatus, ProductSummary, Refund, ShippingAddress,
  TokenResponse, User,
} from './types';

const data = <T>(promise: Promise<{ data: T }>) => promise.then((response) => response.data);

export const authApi = {
  login: (email: string, password: string) => data<TokenResponse>(http.post('/auth/login', { email, password })),
  register: (input: { email: string; password: string; firstName: string; lastName: string; phone: string | null }) =>
    data<User>(http.post('/users', input)),
  me: () => data<User>(http.get('/users/me')),
  updateMe: (input: { firstName: string; lastName: string; phone: string | null }) =>
    data<User>(http.put('/users/me', input)),
};

export const addressApi = {
  list: () => data<Address[]>(http.get('/users/me/addresses')),
  create: (input: AddressInput) => data<Address>(http.post('/users/me/addresses', input)),
  update: (id: string, input: AddressInput) => data<Address>(http.put(`/users/me/addresses/${id}`, input)),
  remove: (id: string) => data<void>(http.delete(`/users/me/addresses/${id}`)),
};

export interface ProductQuery {
  q?: string;
  category?: string;
  brand?: string;
  minPrice?: string;
  maxPrice?: string;
  status?: ProductStatus;
  sort?: string;
  page?: number;
  size?: number;
}

/** Empty form fields must not be sent as filters. */
const compact = (query: object) =>
  Object.fromEntries(Object.entries(query).filter(([, value]) => value !== '' && value !== undefined));

export const catalogApi = {
  products: (query: ProductQuery) => data<Page<ProductSummary>>(http.get('/products', { params: compact(query) })),
  product: (id: string) => data<Product>(http.get(`/products/${id}`)),
  categories: () => data<Category[]>(http.get('/categories')),
  brands: () => data<Brand[]>(http.get('/brands')),
  createProduct: (input: ProductInput) => data<Product>(http.post('/products', input)),
  updateProduct: (id: string, input: ProductInput) => data<Product>(http.put(`/products/${id}`, input)),
  publish: (id: string) => data<Product>(http.patch(`/products/${id}/publish`)),
  archive: (id: string) => data<void>(http.delete(`/products/${id}`)),
  createCategory: (name: string) => data<Category>(http.post('/categories', { name })),
};

export const cartApi = {
  get: () => data<Cart>(http.get('/cart')),
  add: (sku: string, quantity: number) => data<Cart>(http.post('/cart/items', { sku, quantity })),
  update: (id: string, quantity: number) => data<Cart>(http.put(`/cart/items/${id}`, { quantity })),
  remove: (id: string) => data<Cart>(http.delete(`/cart/items/${id}`)),
  clear: () => data<void>(http.delete('/cart')),
};

export const orderApi = {
  checkout: (key: string, shippingAddress: ShippingAddress, paymentSimulation: PaymentSimulation) =>
    data<Order>(http.post('/checkout', { shippingAddress, paymentSimulation },
      { headers: { 'Idempotency-Key': key } })),
  list: (params: { all?: boolean; status?: OrderStatus | ''; page?: number; size?: number }) =>
    data<Page<Order>>(http.get('/orders', { params: compact(params) })),
  get: (id: string) => data<Order>(http.get(`/orders/${id}`)),
  cancel: (id: string) => data<Order>(http.post(`/orders/${id}/cancel`)),
  advance: (id: string, status: OrderStatus) => data<Order>(http.patch(`/orders/${id}/status`, { status })),
  stats: () => data<OrderStats>(http.get('/orders/stats')),
};

export const inventoryApi = {
  get: (sku: string) => data<Inventory>(http.get(`/inventory/${sku}`)),
  list: (page: number) => data<Page<Inventory>>(http.get('/inventory', { params: { page, size: 20 } })),
  create: (sku: string, quantity: number) => data<Inventory>(http.post('/inventory', { sku, quantity })),
  update: (sku: string, quantityOnHand: number) =>
    data<Inventory>(http.put(`/inventory/${sku}`, { quantityOnHand })),
};

export const paymentApi = {
  byOrder: (orderId: string, all = false) =>
    data<Page<Payment>>(http.get('/payments', { params: compact({ orderId, all: all || undefined }) })),
  list: (page: number) => data<Page<Payment>>(http.get('/payments', { params: { all: true, page, size: 20 } })),
  capture: (id: string) => data<Payment>(http.post(`/payments/${id}/capture`)),
  refunds: (id: string) => data<Refund[]>(http.get(`/payments/${id}/refunds`)),
  refund: (id: string, key: string, amount: number, simulation: 'SUCCESS' | 'FAILURE') =>
    data<Refund>(http.post(`/payments/${id}/refunds`, { amount, simulation, reason: 'Requested in admin console' },
      { headers: { 'Idempotency-Key': key } })),
  simulateCallback: (id: string, outcome: 'SUCCESS' | 'FAILURE', deliveries: number) =>
    data<{ deliveries: string[] }>(http.post(`/payments/${id}/simulate-callback`, { outcome, deliveries })),
};
