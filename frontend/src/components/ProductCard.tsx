import { Link } from 'react-router-dom';
import type { ProductSummary } from '../api/types';
import { formatMoney } from '../utils/format';
import { ProductImage } from './ProductImage';

export function ProductCard({ product }: { product: ProductSummary }) {
  return (
    <div className="card h-100 product-card" data-testid="product-card">
      <ProductImage src={product.imageUrl} alt={product.name} className="card-img-top product-image" />
      <div className="card-body d-flex flex-column">
        <div className="small text-muted">{product.category.name}</div>
        <h3 className="h6 card-title">
          <Link to={`/products/${product.id}`} className="stretched-link text-decoration-none text-body">
            {product.name}
          </Link>
        </h3>
        {product.brand && <div className="small text-muted">{product.brand.name}</div>}
        <div className="mt-auto pt-2 fw-semibold">
          {product.variantCount > 1 ? 'From ' : ''}
          {formatMoney(product.minPrice, product.currency)}
        </div>
      </div>
    </div>
  );
}
