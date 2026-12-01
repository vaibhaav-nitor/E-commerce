import { useState } from 'react';
import { Link } from 'react-router-dom';
import { toUiError, type UiError } from '../api/client';
import { cartApi } from '../api/endpoints';
import type { Cart, CartLine } from '../api/types';
import { useCart } from '../cart/CartContext';
import { EmptyState, ErrorAlert, Loading } from '../components/Feedback';
import { ProductImage } from '../components/ProductImage';
import { useAsync } from '../hooks/useAsync';
import { formatMoney } from '../utils/format';

export function CartPage() {
  const { setCart } = useCart();
  const cart = useAsync(async () => {
    const loaded = await cartApi.get();
    setCart(loaded);
    return loaded;
  }, 'cart');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<UiError | null>(null);

  const change = async (action: () => Promise<Cart>) => {
    setBusy(true);
    setError(null);
    try {
      const updated = await action();
      cart.setData(updated);
      setCart(updated);
    } catch (failure) {
      setError(toUiError(failure));
    } finally {
      setBusy(false);
    }
  };

  const clear = () => change(async () => {
    await cartApi.clear();
    return cartApi.get();
  });

  if (cart.loading && !cart.data) return <Loading />;
  if (!cart.data) return <ErrorAlert error={cart.error} onRetry={cart.reload} />;
  if (cart.data.items.length === 0) {
    return (
      <EmptyState title="Your cart is empty">
        <Link to="/products" className="btn btn-primary">Browse products</Link>
      </EmptyState>
    );
  }

  return (
    <div className="row g-4">
      <div className="col-lg-8">
        <div className="d-flex justify-content-between align-items-center mb-3">
          <h1 className="h4 mb-0">Your cart</h1>
          <button type="button" className="btn btn-sm btn-outline-danger" disabled={busy} onClick={() => void clear()}>
            Empty cart
          </button>
        </div>
        <ErrorAlert error={error} />
        <ul className="list-group">
          {cart.data.items.map((line) => (
            <CartRow key={`${line.id}:${line.quantity}`} line={line} busy={busy}
              onQuantity={(quantity) => void change(() => cartApi.update(line.id, quantity))}
              onRemove={() => void change(() => cartApi.remove(line.id))} />
          ))}
        </ul>
      </div>
      <div className="col-lg-4">
        <div className="card card-body">
          <h2 className="h5">Summary</h2>
          <dl className="row mb-0">
            <dt className="col-7 fw-normal">Subtotal</dt>
            <dd className="col-5 text-end" data-testid="cart-subtotal">{formatMoney(cart.data.subtotal)}</dd>
            <dt className="col-7 fw-normal">Shipping</dt>
            <dd className="col-5 text-end">{formatMoney(cart.data.shippingFee)}</dd>
            <dt className="col-7">Total</dt>
            <dd className="col-5 text-end fw-bold" data-testid="cart-total">{formatMoney(cart.data.total)}</dd>
          </dl>
          <Link to="/checkout" className="btn btn-primary mt-3">Proceed to checkout</Link>
        </div>
      </div>
    </div>
  );
}

interface RowProps {
  line: CartLine;
  busy: boolean;
  onQuantity: (quantity: number) => void;
  onRemove: () => void;
}

function CartRow({ line, busy, onQuantity, onRemove }: RowProps) {
  const [quantity, setQuantity] = useState(String(line.quantity));
  const parsed = Number(quantity);
  const changed = Number.isInteger(parsed) && parsed >= 1 && parsed <= 99 && parsed !== line.quantity;

  return (
    <li className="list-group-item d-flex flex-wrap align-items-center gap-3" data-testid="cart-line">
      <ProductImage src={line.imageUrl} alt="" className="thumb" />
      <div className="flex-grow-1">
        <div className="fw-semibold">{line.productName}</div>
        <div className="small text-muted">{line.sku} · {formatMoney(line.unitPrice)} each</div>
      </div>
      <form className="d-flex gap-2" onSubmit={(e) => { e.preventDefault(); if (changed) onQuantity(parsed); }}>
        <input type="number" min={1} max={99} className="form-control form-control-sm quantity-input"
          aria-label={`Quantity of ${line.productName}`} value={quantity}
          onChange={(e) => setQuantity(e.target.value)} />
        <button type="submit" className="btn btn-sm btn-outline-primary" disabled={busy || !changed}>Update</button>
      </form>
      <div className="fw-semibold">{formatMoney(line.lineTotal)}</div>
      <button type="button" className="btn btn-sm btn-link text-danger" disabled={busy} onClick={onRemove}>
        Remove
      </button>
    </li>
  );
}
