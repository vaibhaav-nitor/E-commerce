import { useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { toUiError, type UiError } from '../../api/client';
import { catalogApi } from '../../api/endpoints';
import type { Brand, Category, Product, ProductInput } from '../../api/types';
import { ErrorAlert, Loading } from '../../components/Feedback';
import { useAsync } from '../../hooks/useAsync';

export function AdminProductFormPage() {
  const { id } = useParams();
  const reference = useAsync(async () => {
    const [categories, brands, product] = await Promise.all([
      catalogApi.categories(), catalogApi.brands(), id ? catalogApi.product(id) : Promise.resolve(null),
    ]);
    return { categories, brands, product };
  }, id ?? 'new');

  if (reference.loading) return <Loading />;
  if (!reference.data) return <ErrorAlert error={reference.error} onRetry={reference.reload} />;
  return <ProductForm key={id ?? 'new'} {...reference.data} />;
}

interface VariantRow {
  sku: string;
  name: string;
  price: string;
  active: boolean;
  attributes: Record<string, string>;
  existing: boolean;
}

const toLines = (map: Record<string, string>) => Object.entries(map).map(([k, v]) => `${k}: ${v}`).join('\n');

function fromLines(text: string): Record<string, string> {
  return Object.fromEntries(text.split('\n')
    .map((line) => line.split(/:(.*)/s))
    .filter((parts) => parts.length > 1 && parts[0].trim() && parts[1].trim())
    .map((parts) => [parts[0].trim(), parts[1].trim()]));
}

function ProductForm({ categories, brands, product }:
  { categories: Category[]; brands: Brand[]; product: Product | null }) {
  const navigate = useNavigate();
  const [name, setName] = useState(product?.name ?? '');
  const [description, setDescription] = useState(product?.description ?? '');
  const [categoryId, setCategoryId] = useState(product?.category.id ?? categories[0]?.id ?? '');
  const [brandId, setBrandId] = useState(product?.brand?.id ?? '');
  const [specifications, setSpecifications] = useState(toLines(product?.specifications ?? {}));
  const [imageUrl, setImageUrl] = useState(product?.images[0]?.url ?? '/images/products/default.svg');
  const [variants, setVariants] = useState<VariantRow[]>(
    product?.variants.map((v) => ({
      sku: v.sku, name: v.name, price: v.price?.toString() ?? '', active: v.active, attributes: v.attributes,
      existing: true,
    })) ?? [{ sku: '', name: 'Standard', price: '', active: true, attributes: {}, existing: false }],
  );
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<UiError | null>(null);

  const setVariant = (index: number, change: Partial<VariantRow>) =>
    setVariants(variants.map((v, i) => (i === index ? { ...v, ...change } : v)));

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const input: ProductInput = {
      name, description, categoryId, brandId: brandId || null,
      specifications: fromLines(specifications),
      variants: variants.map((v) => ({
        sku: v.sku.trim().toUpperCase(), name: v.name, price: Number(v.price), active: v.active,
        attributes: v.attributes,
      })),
      // Extra images set through the API are preserved; this form edits the first one.
      images: [
        ...(imageUrl.trim() ? [{ url: imageUrl.trim(), altText: name }] : []),
        ...(product?.images.slice(1).map((i) => ({ url: i.url, altText: i.altText ?? '' })) ?? []),
      ],
    };
    setBusy(true);
    setError(null);
    try {
      if (product) await catalogApi.updateProduct(product.id, input);
      else await catalogApi.createProduct(input);
      navigate('/admin/products');
    } catch (failure) {
      setError(toUiError(failure));
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit}>
      <h1 className="h4">{product ? 'Edit product' : 'New product'}</h1>
      {!product && <p className="small text-muted">New products start as drafts. Publish them from the list.</p>}
      <ErrorAlert error={error} />
      <div className="card card-body mb-3">
        <div className="row g-3">
          <div className="col-md-6">
            <label className="form-label" htmlFor="name">Name</label>
            <input id="name" className="form-control" required maxLength={160} value={name}
              onChange={(e) => setName(e.target.value)} />
          </div>
          <div className="col-md-3">
            <label className="form-label" htmlFor="categoryId">Category</label>
            <select id="categoryId" className="form-select" required value={categoryId}
              onChange={(e) => setCategoryId(e.target.value)}>
              {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
            </select>
          </div>
          <div className="col-md-3">
            <label className="form-label" htmlFor="brandId">Brand</label>
            <select id="brandId" className="form-select" value={brandId} onChange={(e) => setBrandId(e.target.value)}>
              <option value="">No brand</option>
              {brands.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
            </select>
          </div>
          <div className="col-12">
            <label className="form-label" htmlFor="description">Description</label>
            <textarea id="description" className="form-control" required maxLength={4000} rows={3}
              value={description} onChange={(e) => setDescription(e.target.value)} />
          </div>
          <div className="col-md-6">
            <label className="form-label" htmlFor="specifications">Specifications (one “name: value” per line)</label>
            <textarea id="specifications" className="form-control" rows={3} value={specifications}
              onChange={(e) => setSpecifications(e.target.value)} />
          </div>
          <div className="col-md-6">
            <label className="form-label" htmlFor="imageUrl">Image path or URL</label>
            <input id="imageUrl" className="form-control" maxLength={500} value={imageUrl}
              onChange={(e) => setImageUrl(e.target.value)} />
          </div>
        </div>
      </div>

      <div className="card card-body mb-3">
        <h2 className="h6">Variants</h2>
        {variants.map((variant, index) => (
          <div className="row g-2 align-items-end mb-2" key={index}>
            <div className="col-md-4">
              <label className="form-label small" htmlFor={`sku-${index}`}>SKU</label>
              <input id={`sku-${index}`} className="form-control" required readOnly={variant.existing}
                pattern="[A-Za-z0-9][A-Za-z0-9\-]{2,63}" value={variant.sku}
                onChange={(e) => setVariant(index, { sku: e.target.value })} />
            </div>
            <div className="col-md-3">
              <label className="form-label small" htmlFor={`variant-name-${index}`}>Option name</label>
              <input id={`variant-name-${index}`} className="form-control" required maxLength={120}
                value={variant.name} onChange={(e) => setVariant(index, { name: e.target.value })} />
            </div>
            <div className="col-md-2">
              <label className="form-label small" htmlFor={`price-${index}`}>Price (USD)</label>
              <input id={`price-${index}`} type="number" min="0.01" step="0.01" className="form-control" required
                value={variant.price} onChange={(e) => setVariant(index, { price: e.target.value })} />
            </div>
            <div className="col-md-2 form-check ms-2">
              <input id={`active-${index}`} type="checkbox" className="form-check-input" checked={variant.active}
                onChange={(e) => setVariant(index, { active: e.target.checked })} />
              <label className="form-check-label small" htmlFor={`active-${index}`}>Active</label>
            </div>
            {!variant.existing && variants.length > 1 && (
              <div className="col-auto">
                <button type="button" className="btn btn-sm btn-link text-danger"
                  onClick={() => setVariants(variants.filter((_, i) => i !== index))}>Remove</button>
              </div>
            )}
          </div>
        ))}
        <button type="button" className="btn btn-sm btn-outline-secondary align-self-start"
          onClick={() => setVariants([...variants,
            { sku: '', name: '', price: '', active: true, attributes: {}, existing: false }])}>
          Add variant
        </button>
      </div>

      <div className="d-flex gap-2">
        <button type="submit" className="btn btn-primary" disabled={busy}>Save product</button>
        <Link className="btn btn-outline-secondary" to="/admin/products">Cancel</Link>
      </div>
    </form>
  );
}
