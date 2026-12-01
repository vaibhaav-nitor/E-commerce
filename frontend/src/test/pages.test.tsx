import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, AxiosHeaders, type AxiosResponse } from 'axios';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { addressApi, authApi, cartApi, orderApi } from '../api/endpoints';
import type { Cart } from '../api/types';
import { AuthProvider } from '../auth/AuthContext';
import { CartProvider } from '../cart/CartContext';
import { ProtectedRoute } from '../components/ProtectedRoute';
import { CartPage } from '../pages/CartPage';
import { CheckoutPage } from '../pages/CheckoutPage';
import { LoginPage } from '../pages/LoginPage';

const cart: Cart = {
  items: [{
    id: 'line-1', productId: 'p1', sku: 'SKU-1', productName: 'Desk Lamp', unitPrice: 29.99, quantity: 2,
    lineTotal: 59.98, imageUrl: null,
  }],
  itemCount: 2, subtotal: 59.98, shippingFee: 0, total: 59.98, currency: 'USD',
};

function apiError(status: number, code: string, message: string) {
  const config = { url: '/x', headers: new AxiosHeaders() };
  return new AxiosError(message, 'ERR', config, {},
    { status, data: { status, code, message }, config, headers: {}, statusText: '' } as AxiosResponse);
}

function renderAt(path: string, element: React.ReactNode) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <CartProvider>{element}</CartProvider>
      </AuthProvider>
    </MemoryRouter>,
  );
}

beforeEach(() => vi.restoreAllMocks());

describe('CartPage', () => {
  it('shows server-calculated totals', async () => {
    vi.spyOn(cartApi, 'get').mockResolvedValue(cart);

    renderAt('/cart', <CartPage />);

    expect(await screen.findByTestId('cart-total')).toHaveTextContent('$59.98');
    expect(screen.getByLabelText('Quantity of Desk Lamp')).toHaveValue(2);
  });

  it('shows an empty state', async () => {
    vi.spyOn(cartApi, 'get').mockResolvedValue({ ...cart, items: [], itemCount: 0 });

    renderAt('/cart', <CartPage />);

    expect(await screen.findByText('Your cart is empty')).toBeInTheDocument();
  });

  it('shows the API error and lets the user retry', async () => {
    const get = vi.spyOn(cartApi, 'get')
      .mockRejectedValueOnce(apiError(503, 'DATABASE_UNAVAILABLE', 'The service is temporarily unavailable'))
      .mockResolvedValue(cart);

    renderAt('/cart', <CartPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Retry' }));

    expect(await screen.findByTestId('cart-total')).toBeInTheDocument();
    expect(get).toHaveBeenCalledTimes(2);
  });
});

describe('CheckoutPage', () => {
  it('reuses the idempotency key when the same order is retried and changes it when the request changes', async () => {
    vi.spyOn(cartApi, 'get').mockResolvedValue(cart);
    vi.spyOn(addressApi, 'list').mockResolvedValue([{
      id: 'a1', label: 'Home', recipient: 'Ada', line1: '1 Road', line2: null, city: 'Town', state: null,
      postalCode: '12345', country: 'US', phone: null, defaultAddress: true,
    }]);
    const checkout = vi.spyOn(orderApi, 'checkout')
      .mockRejectedValue(apiError(503, 'PRODUCT_SERVICE_UNAVAILABLE', 'Please retry'));

    renderAt('/checkout', <CheckoutPage />);
    const submit = await screen.findByRole('button', { name: 'Place order' });
    await waitFor(() => expect(screen.getByLabelText('Recipient')).toHaveValue('Ada'));
    await userEvent.click(submit);
    await screen.findByText('Please retry');
    await userEvent.click(submit);
    await waitFor(() => expect(checkout).toHaveBeenCalledTimes(2));
    await userEvent.selectOptions(screen.getByLabelText('Payment simulation (testing)'), 'FAILURE');
    await userEvent.click(submit);
    await waitFor(() => expect(checkout).toHaveBeenCalledTimes(3));

    const keys = checkout.mock.calls.map(([key]) => key);
    expect(keys[1]).toBe(keys[0]);
    expect(keys[2]).not.toBe(keys[0]);
    expect(checkout.mock.calls[2][2]).toBe('FAILURE');
  });
});

describe('authentication', () => {
  it('shows the server message for bad credentials', async () => {
    vi.spyOn(authApi, 'login')
      .mockRejectedValue(apiError(401, 'INVALID_CREDENTIALS', 'Email or password is incorrect'));

    renderAt('/login', <LoginPage />);
    await userEvent.type(screen.getByLabelText('Email'), 'a@example.com');
    await userEvent.type(screen.getByLabelText('Password'), 'nope');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Email or password is incorrect');
  });

  it('keeps customers out of the admin area', async () => {
    sessionStorage.setItem('testmart.token', 'token');
    vi.spyOn(authApi, 'me').mockResolvedValue({
      id: 'u1', email: 'c@example.com', firstName: 'C', lastName: 'U', phone: null, status: 'ACTIVE',
      roles: ['CUSTOMER'], createdAt: new Date().toISOString(),
    });
    vi.spyOn(cartApi, 'get').mockResolvedValue({ ...cart, items: [], itemCount: 0 });

    renderAt('/admin', (
      <Routes>
        <Route element={<ProtectedRoute admin />}>
          <Route path="/admin" element={<div>secret admin page</div>} />
        </Route>
      </Routes>
    ));

    expect(await screen.findByText('Administrator access required')).toBeInTheDocument();
    expect(screen.queryByText('secret admin page')).not.toBeInTheDocument();
  });
});
