import { expect, test } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import {
  ADMIN, addCurrentProductToCart, browseTo, newCustomer, placeOrder, signIn,
} from '../support/helpers';

test.describe.serial('administrator and testing console', () => {
  const suffix = randomUUID().slice(0, 6).toUpperCase();
  const productName = `E2E Gadget ${suffix}`;
  const sku = `E2E-GADGET-${suffix}`;

  test('creates, publishes and stocks a product', async ({ page }) => {
    await signIn(page, ADMIN.email, ADMIN.password);
    await expect(page.getByRole('heading', { name: 'Dashboard' })).toBeVisible();
    await expect(page.getByText('Orders by status')).toBeVisible();

    await page.getByRole('link', { name: 'Products', exact: true }).last().click();
    await page.getByRole('link', { name: 'New product' }).click();
    await page.getByLabel('Name', { exact: true }).fill(productName);
    await page.getByLabel('Description').fill('Created through the admin console');
    await page.getByLabel('SKU').fill(sku);
    await page.getByLabel('Price (USD)').fill('25.00');
    await page.getByRole('button', { name: 'Save product' }).click();

    await page.getByLabel('Search products').fill(productName);
    const row = page.getByRole('row', { name: new RegExp(productName) });
    await row.getByRole('button', { name: 'Publish' }).click();
    await expect(row).toContainText('Published');

    await row.getByRole('link', { name: 'Edit' }).click();
    await page.getByLabel('Price (USD)').fill('27.50');
    await page.getByRole('button', { name: 'Save product' }).click();
    await page.getByLabel('Search products').fill(productName);
    await expect(page.getByRole('row', { name: new RegExp(productName) })).toContainText('$27.50');

    // The inventory record arrives through the ProductCreated event.
    await expect.poll(async () => (await page.request.get(`/api/v1/inventory/${sku}`)).status()).toBe(200);
    await page.getByRole('link', { name: 'Inventory' }).click();
    const quantity = page.getByLabel(`On hand for ${sku}`);
    for (let next = 0; next < 10 && !(await quantity.isVisible()); next++) {
      await page.getByRole('button', { name: 'Next' }).click();
    }
    await quantity.fill('7');
    await page.getByRole('row', { name: new RegExp(sku) }).getByRole('button', { name: 'Save' }).click();
    await expect.poll(async () => (await (await page.request.get(`/api/v1/inventory/${sku}`)).json()).available)
      .toBe(7);
  });

  test('drives a pending payment through duplicate callbacks, fulfilment and refund', async ({ browser }) => {
    const customer = newCustomer();
    const shopperContext = await browser.newContext();
    const shopper = await shopperContext.newPage();
    expect((await shopper.request.post('/api/v1/users', { data: customer })).status()).toBe(201);
    await signIn(shopper, customer.email, customer.password);
    await browseTo(shopper, productName);
    await addCurrentProductToCart(shopper);
    const orderId = await placeOrder(shopper, 'PENDING');
    await expect(shopper.getByTestId('order-status')).toHaveAttribute('data-status', 'PENDING_PAYMENT');

    const adminContext = await browser.newContext();
    const admin = await adminContext.newPage();
    await signIn(admin, ADMIN.email, ADMIN.password);
    await admin.getByRole('link', { name: 'Payments & simulation' }).click();
    const paymentRow = admin.getByTestId(`payment-${orderId}`);
    await expect(async () => {
      await admin.getByRole('button', { name: 'Refresh' }).click();
      await expect(paymentRow.getByRole('button', { name: 'Approve twice' })).toBeVisible({ timeout: 1000 });
    }).toPass();
    await paymentRow.getByRole('button', { name: 'Approve twice' }).click();
    await expect(admin.getByRole('status')).toContainText('PROCESSED, DUPLICATE');

    // The shopper's page is polling and updates by itself.
    await expect(shopper.getByRole('heading', { name: 'Order confirmed' })).toBeVisible();

    await paymentRow.getByRole('button', { name: 'Capture' }).click();
    await paymentRow.getByRole('button', { name: 'Refund' }).click();
    await admin.getByLabel('Amount').fill('5.00');
    await admin.getByRole('button', { name: 'Submit refund' }).click();
    await expect(admin.getByRole('status')).toContainText('Refund completed');
    await expect(paymentRow).toContainText('Partially refunded');

    await admin.getByRole('link', { name: 'Orders', exact: true }).click();
    await admin.goto(`/orders/${orderId}`);
    await expect(admin.getByTestId('order-status')).toHaveAttribute('data-status', 'CONFIRMED');

    await shopperContext.close();
    await adminContext.close();
  });

  test('keeps customers out of the admin area and its APIs', async ({ page }) => {
    await signIn(page, 'bob@example.com', process.env.SEED_USER_PASSWORD ?? 'Customer123!');
    await expect(page.getByRole('link', { name: 'Admin' })).toHaveCount(0);
    await page.goto('/admin');
    await expect(page.getByText('Administrator access required')).toBeVisible();
    const token = await page.evaluate(() => sessionStorage.getItem('testmart.token'));
    const response = await page.request.get('/api/v1/orders/stats', {
      headers: { Authorization: `Bearer ${token}` },
    });
    expect(response.status()).toBe(403);
  });
});
