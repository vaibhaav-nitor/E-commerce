import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { newIdempotencyKey, toUiError, type UiError } from '../api/client';
import { addressApi, cartApi, orderApi } from '../api/endpoints';
import { PAYMENT_SIMULATIONS, type PaymentSimulation } from '../api/types';
import { useCart } from '../cart/CartContext';
import { AddressFields, emptyAddress, toShippingAddress, type AddressForm } from '../components/AddressFields';
import { EmptyState, ErrorAlert, Loading } from '../components/Feedback';
import { useAsync } from '../hooks/useAsync';
import { formatMoney, humanise } from '../utils/format';

export function CheckoutPage() {
  const navigate = useNavigate();
  const { setCart, refresh } = useCart();
  const cart = useAsync(() => cartApi.get(), 'checkout-cart');
  const addresses = useAsync(() => addressApi.list(), 'checkout-addresses');
  const [address, setAddress] = useState<AddressForm>(emptyAddress);
  const [simulation, setSimulation] = useState<PaymentSimulation>('SUCCESS');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<UiError | null>(null);
  // One key per distinct request: retrying after a lost response returns the same order.
  const attempt = useRef<{ body: string; key: string } | null>(null);

  const choose = (id: string) => {
    const saved = addresses.data?.find((a) => a.id === id);
    setAddress(saved
      ? {
          recipient: saved.recipient, line1: saved.line1, line2: saved.line2 ?? '', city: saved.city,
          state: saved.state ?? '', postalCode: saved.postalCode, country: saved.country, phone: saved.phone ?? '',
        }
      : emptyAddress);
  };

  const preferred = addresses.data?.find((a) => a.defaultAddress)?.id;
  const prefilled = useRef(false);
  useEffect(() => {
    if (preferred && !prefilled.current) {
      prefilled.current = true;
      choose(preferred);
    }
  });

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const shipping = toShippingAddress(address);
    const body = JSON.stringify([shipping, simulation]);
    if (attempt.current?.body !== body) {
      attempt.current = { body, key: newIdempotencyKey() };
    }
    setBusy(true);
    setError(null);
    try {
      const order = await orderApi.checkout(attempt.current.key, shipping, simulation);
      setCart(null);
      refresh().catch(() => setCart(null));
      navigate(`/payment-result/${order.id}`);
    } catch (failure) {
      const ui = toUiError(failure);
      setError(ui);
      setBusy(false);
      // The server may have repriced or changed the cart; show what it holds now.
      if (['PRICE_CHANGED', 'CART_CHANGED', 'CART_EMPTY'].includes(ui.code)) {
        void cart.reload();
      }
    }
  };

  if ((cart.loading && !cart.data) || (addresses.loading && !addresses.data)) return <Loading />;
  if (!cart.data) return <ErrorAlert error={cart.error} onRetry={cart.reload} />;
  if (cart.data.items.length === 0) {
    return (
      <EmptyState title="Your cart is empty">
        <ErrorAlert error={error} />
        <Link to="/products" className="btn btn-primary">Browse products</Link>
      </EmptyState>
    );
  }

  return (
    <form className="row g-4" onSubmit={submit}>
      <div className="col-lg-8">
        <h1 className="h4">Checkout</h1>
        <ErrorAlert error={error} />
        <ErrorAlert error={addresses.error} onRetry={addresses.reload} />
        <section className="card card-body mb-3">
          <h2 className="h6">Shipping address</h2>
          {addresses.data && addresses.data.length > 0 && (
            <>
              <label className="form-label" htmlFor="saved-address">Saved addresses</label>
              <select id="saved-address" className="form-select mb-3" defaultValue={preferred ?? ''}
                onChange={(e) => choose(e.target.value)}>
                <option value="">Enter a new address</option>
                {addresses.data.map((a) => <option key={a.id} value={a.id}>{a.label} – {a.line1}</option>)}
              </select>
            </>
          )}
          <AddressFields value={address} onChange={setAddress} />
        </section>
        <section className="card card-body border-warning">
          <h2 className="h6">Mock payment</h2>
          <p className="small text-muted">
            No card details are collected. Choose the outcome the mock payment gateway should produce.
          </p>
          <label className="form-label" htmlFor="simulation">Payment simulation (testing)</label>
          <select id="simulation" className="form-select" value={simulation}
            onChange={(e) => setSimulation(e.target.value as PaymentSimulation)}>
            {PAYMENT_SIMULATIONS.map((s) => <option key={s} value={s}>{humanise(s)}</option>)}
          </select>
        </section>
      </div>
      <div className="col-lg-4">
        <div className="card card-body">
          <h2 className="h5">Order summary</h2>
          <ul className="list-unstyled small">
            {cart.data.items.map((line) => (
              <li key={line.id} className="d-flex justify-content-between">
                <span>{line.quantity} × {line.productName}</span>
                <span>{formatMoney(line.lineTotal)}</span>
              </li>
            ))}
          </ul>
          <div className="d-flex justify-content-between small">
            <span>Shipping</span><span>{formatMoney(cart.data.shippingFee)}</span>
          </div>
          <div className="d-flex justify-content-between fw-bold border-top pt-2 mt-2">
            <span>Total</span><span data-testid="checkout-total">{formatMoney(cart.data.total)}</span>
          </div>
          <button type="submit" className="btn btn-primary mt-3" disabled={busy}>
            {busy ? 'Placing order…' : 'Place order'}
          </button>
        </div>
      </div>
    </form>
  );
}
