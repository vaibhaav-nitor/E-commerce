import { useState } from 'react';
import { Link } from 'react-router-dom';
import { toUiError, type UiError } from '../../api/client';
import { catalogApi } from '../../api/endpoints';
import type { ProductStatus } from '../../api/types';
import { EmptyState, ErrorAlert, Loading } from '../../components/Feedback';
import { Pagination } from '../../components/Pagination';
import { StatusBadge } from '../../components/StatusBadge';
import { useAsync } from '../../hooks/useAsync';
import { formatMoney } from '../../utils/format';

export function AdminProductsPage() {
  const [page, setPage] = useState(0);
  const [q, setQ] = useState('');
  const [status, setStatus] = useState<ProductStatus | ''>('');
  const products = useAsync(
    () => catalogApi.products({ q, status: status || undefined, page, size: 15, sort: 'createdAt,desc' }),
    `${page}|${q}|${status}`,
  );
  const [error, setError] = useState<UiError | null>(null);

  const run = async (action: () => Promise<unknown>) => {
    setError(null);
    try {
      await action();
      await products.reload();
    } catch (failure) {
      setError(toUiError(failure));
    }
  };

  return (
    <>
      <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3">
        <h1 className="h4 mb-0">Products</h1>
        <Link className="btn btn-primary" to="/admin/products/new">New product</Link>
      </div>
      <div className="row g-2 mb-3">
        <div className="col-md-6">
          <input type="search" className="form-control" placeholder="Search name, description or SKU"
            aria-label="Search products" value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} />
        </div>
        <div className="col-md-3">
          <select className="form-select" aria-label="Product status" value={status}
            onChange={(e) => { setStatus(e.target.value as ProductStatus | ''); setPage(0); }}>
            <option value="">All statuses</option>
            <option value="DRAFT">Draft</option>
            <option value="PUBLISHED">Published</option>
            <option value="ARCHIVED">Archived</option>
          </select>
        </div>
      </div>
      <ErrorAlert error={products.error} onRetry={products.reload} />
      <ErrorAlert error={error} />
      {products.loading && !products.data && <Loading />}
      {products.data?.items.length === 0 && <EmptyState title="No products found" />}
      {products.data && products.data.items.length > 0 && (
        <div className="table-responsive card">
          <table className="table align-middle mb-0">
            <thead><tr><th>Name</th><th>Category</th><th>Status</th><th className="text-end">From</th><th /></tr></thead>
            <tbody>
              {products.data.items.map((p) => (
                <tr key={p.id}>
                  <td>{p.name}<div className="small text-muted">{p.defaultSku}</div></td>
                  <td>{p.category.name}</td>
                  <td><StatusBadge status={p.status} /></td>
                  <td className="text-end">{formatMoney(p.minPrice)}</td>
                  <td className="text-end text-nowrap">
                    <Link className="btn btn-sm btn-outline-primary me-1" to={`/admin/products/${p.id}`}>Edit</Link>
                    {p.status !== 'PUBLISHED' && (
                      <button type="button" className="btn btn-sm btn-outline-success me-1"
                        onClick={() => void run(() => catalogApi.publish(p.id))}>Publish</button>
                    )}
                    {p.status !== 'ARCHIVED' && (
                      <button type="button" className="btn btn-sm btn-outline-danger"
                        onClick={() => {
                          if (window.confirm(`Archive ${p.name}?`)) void run(() => catalogApi.archive(p.id));
                        }}>Archive</button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {products.data && <Pagination page={page} totalPages={products.data.totalPages} onChange={setPage} />}
    </>
  );
}
