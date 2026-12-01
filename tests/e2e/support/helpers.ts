import { expect, type APIRequestContext, type Page } from '@playwright/test';
import { randomUUID } from 'node:crypto';

export const ADMIN = { email: 'admin@example.com', password: process.env.SEED_ADMIN_PASSWORD ?? 'Admin123!' };

export function newCustomer() {
  return { email: `e2e-${randomUUID()}@example.com`, password: 'Passw0rd!e2e', firstName: 'Eve', lastName: 'Tester' };
}

export async function signIn(page: Page, email: string, password: string) {
  await page.goto('/login');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('button', { name: 'Sign out' })).toBeVisible();
}

/** Read stock through the public API, independently of what the UI shows. */
export async function stockOf(request: APIRequestContext, sku: string) {
  const response = await request.get(`/api/v1/inventory/${sku}`);
  expect(response.ok()).toBeTruthy();
  return (await response.json()) as { quantityOnHand: number; quantityReserved: number; available: number };
}

export async function browseTo(page: Page, productName: string) {
  await page.goto('/products');
  await page.getByLabel('Search').fill(productName);
  await page.getByRole('button', { name: 'Apply' }).click();
  await expect(page.getByTestId('product-card')).toHaveCount(1);
  await page.getByRole('link', { name: productName }).click();
  await expect(page.getByRole('heading', { level: 1, name: productName })).toBeVisible();
}

export async function addCurrentProductToCart(page: Page) {
  await page.getByRole('button', { name: 'Add to cart' }).click();
  await expect(page.getByText('Added to your cart.')).toBeVisible();
}

export async function fillShippingAddress(page: Page) {
  await page.getByLabel('Recipient').fill('Eve Tester');
  await page.getByLabel('Address line 1').fill('1 Test Street');
  await page.getByLabel('City').fill('Springfield');
  await page.getByLabel('Postal code').fill('62701');
  await page.getByLabel('Country code').fill('US');
}

export async function placeOrder(page: Page, simulation: string) {
  await page.getByTestId('nav-cart').click();
  await page.getByRole('link', { name: 'Proceed to checkout' }).click();
  await fillShippingAddress(page);
  await page.getByLabel('Payment simulation (testing)').selectOption(simulation);
  await page.getByRole('button', { name: 'Place order' }).click();
  await expect(page).toHaveURL(/\/payment-result\//);
  return page.url().split('/').pop()!;
}
