import { expect, test } from '@playwright/test';

test('the storefront is usable on a phone', async ({ page }) => {
  await page.goto('/');
  const productsLink = page.getByRole('navigation').getByRole('link', { name: 'Products' });
  await expect(productsLink).toBeHidden();

  await page.getByRole('button', { name: 'Toggle navigation' }).click();
  await productsLink.click();

  await expect(page.getByTestId('product-card').first()).toBeVisible();
  // The menu closes after navigating and nothing overflows sideways.
  await expect(productsLink).toBeHidden();
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  expect(overflow).toBeLessThanOrEqual(0);
});
