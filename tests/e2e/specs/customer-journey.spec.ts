import { expect, test } from '@playwright/test';
import {
  addCurrentProductToCart, browseTo, newCustomer, placeOrder, signIn, stockOf,
} from '../support/helpers';

const SUCCESS_PRODUCT = { name: 'Yoga Mat', sku: 'SPRT-YOGA-001' };
const FAILURE_PRODUCT = { name: 'LED Desk Lamp', sku: 'HOME-LAMP-001' };

test.describe.serial('customer purchase journey', () => {
  const customer = newCustomer();

  test('registers a new customer', async ({ page }) => {
    await page.goto('/register');
    await page.getByLabel('First name').fill(customer.firstName);
    await page.getByLabel('Last name').fill(customer.lastName);
    await page.getByLabel('Email').fill(customer.email);
    await page.getByLabel('Password').fill(customer.password);
    await page.getByRole('button', { name: 'Register' }).click();

    await expect(page.getByText('Account created. You can sign in now.')).toBeVisible();
  });

  test('buys a product with a successful payment', async ({ page, request }) => {
    const before = await stockOf(request, SUCCESS_PRODUCT.sku);

    await signIn(page, customer.email, customer.password);
    await browseTo(page, SUCCESS_PRODUCT.name);
    await addCurrentProductToCart(page);
    await expect(page.getByTestId('cart-count')).toHaveText('1');
    const orderId = await placeOrder(page, 'SUCCESS');

    await expect(page.getByRole('heading', { name: 'Order confirmed' })).toBeVisible();
    await expect(page.getByTestId('order-status')).toHaveAttribute('data-status', 'CONFIRMED');

    await page.getByRole('link', { name: 'View order' }).click();
    await expect(page).toHaveURL(new RegExp(`/orders/${orderId}$`));
    await expect(page.getByTestId('payment-status')).toHaveAttribute('data-status', 'AUTHORIZED');
    await page.getByRole('link', { name: 'My orders' }).click();
    await expect(page.getByTestId('order-row')).toHaveCount(1);

    const after = await stockOf(request, SUCCESS_PRODUCT.sku);
    expect(after.quantityOnHand).toBe(before.quantityOnHand - 1);
    expect(after.quantityReserved).toBe(before.quantityReserved);
  });

  test('a failed payment cancels the order and releases the stock', async ({ page, request }) => {
    const before = await stockOf(request, FAILURE_PRODUCT.sku);

    await signIn(page, customer.email, customer.password);
    await browseTo(page, FAILURE_PRODUCT.name);
    await addCurrentProductToCart(page);
    await placeOrder(page, 'FAILURE');

    await expect(page.getByRole('heading', { name: 'Payment unsuccessful' })).toBeVisible();
    await expect(page.getByTestId('order-status')).toHaveAttribute('data-status', 'CANCELLED');
    await expect(page.getByTestId('cancellation-reason')).toContainText('PAYMENT_DECLINED');

    await expect.poll(() => stockOf(request, FAILURE_PRODUCT.sku)).toMatchObject({
      quantityOnHand: before.quantityOnHand,
      quantityReserved: before.quantityReserved,
      available: before.available,
    });
    await page.getByRole('link', { name: 'My orders' }).click();
    await expect(page.getByTestId('order-row')).toHaveCount(2);
  });

  test('manages profile and addresses, which prefill checkout', async ({ page }) => {
    await signIn(page, customer.email, customer.password);
    await page.getByTestId('nav-profile').click();
    await page.getByLabel('Phone (optional)').fill('+15551230000');
    await page.getByRole('button', { name: 'Save changes' }).click();
    await expect(page.getByText('Profile saved.')).toBeVisible();

    await page.getByRole('link', { name: 'Manage addresses' }).click();
    await page.getByRole('button', { name: 'Add address' }).click();
    await page.getByLabel('Recipient').fill('Eve At Work');
    await page.getByLabel('Address line 1').fill('9 Office Park');
    await page.getByLabel('City').fill('Springfield');
    await page.getByLabel('Postal code').fill('62702');
    await page.getByRole('button', { name: 'Save address' }).click();
    await expect(page.getByTestId('address-card')).toContainText('9 Office Park');

    await browseTo(page, SUCCESS_PRODUCT.name);
    await addCurrentProductToCart(page);
    await page.getByTestId('nav-cart').click();
    await page.getByLabel(`Quantity of ${SUCCESS_PRODUCT.name}`).fill('3');
    await page.getByRole('button', { name: 'Update' }).click();
    await expect(page.getByTestId('cart-subtotal')).toHaveText('$66.00');
    await page.getByRole('link', { name: 'Proceed to checkout' }).click();
    await expect(page.getByLabel('Recipient')).toHaveValue('Eve At Work');
    await page.goBack();
    await page.getByRole('button', { name: 'Remove' }).click();
    await expect(page.getByText('Your cart is empty')).toBeVisible();
  });
});

test.describe('catalogue and errors', () => {
  test('filters and sorts products and shows an empty state', async ({ page }) => {
    await page.goto('/products');
    await page.getByLabel('Category').selectOption('books');
    await page.getByLabel('Sort by').selectOption('price,asc');
    await expect(page).toHaveURL(/category=books/);
    await expect(page.getByTestId('product-card')).toHaveCount(4);
    await expect(page.getByTestId('product-card').first()).toContainText('Everyday Cooking');

    await page.getByLabel('Search').fill('no-such-product-xyz');
    await page.getByRole('button', { name: 'Apply' }).click();
    await expect(page.getByText('No products match your filters')).toBeVisible();
  });

  test('marks sold-out products', async ({ page }) => {
    await browseTo(page, 'Sold-out Air Fryer');
    await expect(page.getByTestId('stock-level')).toHaveText('Out of stock');
    await expect(page.getByRole('button', { name: 'Add to cart' })).toBeDisabled();
  });

  test('rejects wrong credentials with a message', async ({ page }) => {
    await page.goto('/login');
    await page.getByLabel('Email').fill('alice@example.com');
    await page.getByLabel('Password').fill('definitely-wrong-1');
    await page.getByRole('button', { name: 'Sign in' }).click();
    await expect(page.getByRole('alert')).toContainText('Email or password is incorrect');
  });

  test('redirects anonymous visitors to sign in and back again', async ({ page }) => {
    await page.goto('/orders');
    await expect(page).toHaveURL(/\/login$/);
    await page.getByLabel('Email').fill('alice@example.com');
    await page.getByLabel('Password').fill(process.env.SEED_USER_PASSWORD ?? 'Customer123!');
    await page.getByRole('button', { name: 'Sign in' }).click();
    await expect(page).toHaveURL(/\/orders$/);
    await expect(page.getByTestId('order-row').first()).toBeVisible();
  });
});
