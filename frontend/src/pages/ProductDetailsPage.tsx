import { useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { toUiError, type UiError } from '../api/client';
import { cartApi, catalogApi, inventoryApi } from '../api/endpoints';
import type { Variant } from '../api/types';
import { useAuth } from '../auth/AuthContext';
import { useCart } from '../cart/CartContext';
import { ErrorAlert, Loading } from '../components/Feedback';
import { ProductImage } from '../components/ProductImage';
import { useAsync } from '../hooks/useAsync';
import { formatMoney, humanise } from '../utils/format';

export function ProductDetailsPage() {
  const { id = '' } = useParams();
  const { data: product, error, loading, reload } = useAsync(() => catalogApi.product(id), id);

  if (loading) return <Loading />;
  if (error || !product) return <ErrorAlert error={error} onRetry={reload} />;

  const variants = product.variants.filter((v) => v.active && v.price !== null);
  return (
    <div className="row g-4">
      <div className="col-md-5">
        <ProductImage src={product.images[0]?.url ?? null} alt={product.images[0]?.altText ?? product.name}
          className="img-fluid rounded-3 border w-100 product-image" />
      </div>
      <div className="col-md-7">
        <nav className="small mb-2">
          <Link to={`/products?category=${product.category.slug}`}>{product.category.name}</Link>
        </nav>
        <h1 className="h3">{product.name}</h1>
        {product.brand && <div className="text-muted">{product.brand.name}</div>}
        <p className="mt-3">{product.description}</p>
        {variants.length > 0
          ? <Purchase key={product.id} variants={variants} />
          : <div className="alert alert-warning">This product is currently unavailable.</div>}
        {Object.keys(product.specifications).length > 0 && (
          <>
            <h2 className="h6 mt-4">Specifications</h2>
            <table className="table table-sm">
              <tbody>
                {Object.entries(product.specifications).map(([name, value]) => (
                  <tr key={name}><th scope="row">{humanise(name.toUpperCase())}</th><td>{value}</td></tr>
                ))}
              </tbody>
            </table>
          </>
        )}
      </div>
    </div>
  );
}

function Purchase({ variants }: { variants: Variant[] }) {
  const [sku, setSku] = useState(variants[0].sku);
  const [quantity, setQuantity] = useState(1);
  const [busy, setBusy] = useState(false);
  const [added, setAdded] = useState(false);
  const [failure, setFailure] = useState<UiError | null>(null);
  const { user } = useAuth();
  const { setCart } = useCart();
  const navigate = useNavigate();
  const location = useLocation();
  const stock = useAsync(() => inventoryApi.get(sku), sku);
  const variant = variants.find((v) => v.sku === sku) ?? variants[0];
  const available = stock.data?.available ?? 0;

  const add = async (event: FormEvent) => {
    event.preventDefault();
    if (!user) {
      navigate('/login', { state: { from: location.pathname } });
      return;
    }
    setBusy(true);
    setFailure(null);
    setAdded(false);
    try {
      setCart(await cartApi.add(sku, quantity));
      setAdded(true);
    } catch (error) {
      setFailure(toUiError(error));
    } finally {
      setBusy(false);
    }
  };

  return (
    <form onSubmit={add}>
      <div className="h4" data-testid="product-price">{formatMoney(variant.price, variant.currency)}</div>
      <div className="small mb-3" data-testid="stock-level" aria-live="polite">
        {stock.loading && 'Checking availability…'}
        {!stock.loading && stock.error && 'Availability unknown'}
        {!stock.loading && stock.data && (available > 0
          ? <span className="text-success">In stock ({available} available)</span>
          : <span className="text-danger">Out of stock</span>)}
      </div>
      <div className="d-flex flex-wrap gap-3 align-items-end mb-3">
        {variants.length > 1 && (
          <div>
            <label className="form-label" htmlFor="variant">Option</label>
            <select id="variant" className="form-select" value={sku}
              onChange={(e) => { setSku(e.target.value); setAdded(false); setFailure(null); }}>
              {variants.map((v) => <option key={v.sku} value={v.sku}>{v.name}</option>)}
            </select>
          </div>
        )}
        <div>
          <label className="form-label" htmlFor="quantity">Quantity</label>
          <input id="quantity" type="number" min={1} max={99} required className="form-control quantity-input"
            value={quantity} onChange={(e) => setQuantity(Number(e.target.value))} />
        </div>
        <button type="submit" className="btn btn-primary" disabled={busy || (!stock.error && available <= 0)}>
          {busy ? 'Adding…' : 'Add to cart'}
        </button>
      </div>
      <ErrorAlert error={failure} />
      {added && (
        <div className="alert alert-success" role="status">Added to your cart. <Link to="/cart">View cart</Link></div>
      )}
    </form>
  );
}
