import { useEffect, useState, type FormEvent } from 'react';
import { useSearchParams } from 'react-router-dom';
import { catalogApi } from '../api/endpoints';
import { EmptyState, ErrorAlert, Loading } from '../components/Feedback';
import { Pagination } from '../components/Pagination';
import { ProductCard } from '../components/ProductCard';
import { useAsync } from '../hooks/useAsync';

const SORTS = [
  { value: 'createdAt,desc', label: 'Newest' },
  { value: 'price,asc', label: 'Price: low to high' },
  { value: 'price,desc', label: 'Price: high to low' },
  { value: 'name,asc', label: 'Name: A to Z' },
];

/** Filters live in the URL, so results can be shared, bookmarked and navigated with Back. */
export function ProductsPage() {
  const [params, setParams] = useSearchParams();
  const query = {
    q: params.get('q') ?? '',
    category: params.get('category') ?? '',
    brand: params.get('brand') ?? '',
    minPrice: params.get('minPrice') ?? '',
    maxPrice: params.get('maxPrice') ?? '',
    sort: params.get('sort') ?? SORTS[0].value,
    page: Number(params.get('page') ?? 0) || 0,
    size: 12,
  };
  const [draft, setDraft] = useState({ q: query.q, minPrice: query.minPrice, maxPrice: query.maxPrice });
  useEffect(() => {
    setDraft({ q: query.q, minPrice: query.minPrice, maxPrice: query.maxPrice });
  }, [query.q, query.minPrice, query.maxPrice]);

  const categories = useAsync(() => catalogApi.categories(), 'categories');
  const brands = useAsync(() => catalogApi.brands(), 'brands');
  const results = useAsync(() => catalogApi.products(query), params.toString());

  const apply = (changes: Record<string, string>) => {
    const next = new URLSearchParams(params);
    Object.entries({ page: '', ...changes }).forEach(([key, value]) => {
      if (value) next.set(key, value);
      else next.delete(key);
    });
    setParams(next);
  };

  const submit = (event: FormEvent) => {
    event.preventDefault();
    apply(draft);
  };

  return (
    <div className="row g-4">
      <aside className="col-lg-3">
        <form className="card card-body" onSubmit={submit}>
          <label className="form-label" htmlFor="search">Search</label>
          <input id="search" type="search" className="form-control mb-3" maxLength={100} value={draft.q}
            onChange={(e) => setDraft({ ...draft, q: e.target.value })} />

          <label className="form-label" htmlFor="category">Category</label>
          <select id="category" className="form-select mb-3" value={query.category}
            onChange={(e) => apply({ category: e.target.value })}>
            <option value="">All categories</option>
            {categories.data?.map((c) => <option key={c.id} value={c.slug}>{c.name}</option>)}
          </select>

          <label className="form-label" htmlFor="brand">Brand</label>
          <select id="brand" className="form-select mb-3" value={query.brand}
            onChange={(e) => apply({ brand: e.target.value })}>
            <option value="">All brands</option>
            {brands.data?.map((b) => <option key={b.id} value={b.slug}>{b.name}</option>)}
          </select>

          <div className="row g-2 mb-3">
            <div className="col-6">
              <label className="form-label" htmlFor="minPrice">Min price</label>
              <input id="minPrice" type="number" min="0" step="0.01" className="form-control" value={draft.minPrice}
                onChange={(e) => setDraft({ ...draft, minPrice: e.target.value })} />
            </div>
            <div className="col-6">
              <label className="form-label" htmlFor="maxPrice">Max price</label>
              <input id="maxPrice" type="number" min="0" step="0.01" className="form-control" value={draft.maxPrice}
                onChange={(e) => setDraft({ ...draft, maxPrice: e.target.value })} />
            </div>
          </div>
          <button type="submit" className="btn btn-primary">Apply</button>
          <button type="button" className="btn btn-link mt-1" onClick={() => setParams(new URLSearchParams())}>
            Clear filters
          </button>
        </form>
      </aside>

      <section className="col-lg-9">
        <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3">
          <h1 className="h4 mb-0">Products</h1>
          <div className="d-flex align-items-center gap-2">
            <label className="small text-nowrap" htmlFor="sort">Sort by</label>
            <select id="sort" className="form-select form-select-sm" value={query.sort}
              onChange={(e) => apply({ sort: e.target.value })}>
              {SORTS.map((s) => <option key={s.value} value={s.value}>{s.label}</option>)}
            </select>
          </div>
        </div>
        <ErrorAlert error={results.error} onRetry={results.reload} />
        {results.loading && <Loading />}
        {!results.loading && results.data && results.data.items.length === 0 && (
          <EmptyState title="No products match your filters">
            <p className="mb-0">Try a different search or clear the filters.</p>
          </EmptyState>
        )}
        {!results.loading && results.data && (
          <>
            <div className="row row-cols-1 row-cols-sm-2 row-cols-xl-3 g-3">
              {results.data.items.map((product) => (
                <div className="col" key={product.id}><ProductCard product={product} /></div>
              ))}
            </div>
            <Pagination page={results.data.page} totalPages={results.data.totalPages}
              onChange={(page) => apply({ page: String(page) })} />
          </>
        )}
      </section>
    </div>
  );
}
