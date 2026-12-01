import { catalogApi, orderApi } from '../../api/endpoints';
import { ORDER_STATUSES } from '../../api/types';
import { ErrorAlert, Loading } from '../../components/Feedback';
import { StatusBadge } from '../../components/StatusBadge';
import { useAsync } from '../../hooks/useAsync';
import { formatMoney } from '../../utils/format';

export function AdminDashboardPage() {
  const stats = useAsync(() => orderApi.stats(), 'stats');
  const products = useAsync(() => catalogApi.products({ size: 1 }), 'product-count');
  const totalOrders = stats.data ? Object.values(stats.data.ordersByStatus).reduce((a, b) => a + b, 0) : 0;

  const tiles = [
    { label: 'Orders', value: stats.data ? String(totalOrders) : '—' },
    { label: 'Confirmed revenue', value: formatMoney(stats.data?.revenue) },
    { label: 'Products', value: products.data ? String(products.data.totalElements) : '—' },
    { label: 'Low-stock SKUs (≤ 5)', value: stats.data ? String(stats.data.lowStockSkus) : '—' },
  ];

  return (
    <>
      <div className="d-flex justify-content-between align-items-center mb-3">
        <h1 className="h4 mb-0">Dashboard</h1>
        <button type="button" className="btn btn-sm btn-outline-secondary"
          onClick={() => { void stats.reload(); void products.reload(); }}>
          Refresh
        </button>
      </div>
      <ErrorAlert error={stats.error} onRetry={stats.reload} />
      <ErrorAlert error={products.error} onRetry={products.reload} />
      {stats.loading && !stats.data && <Loading />}
      <div className="row row-cols-2 row-cols-lg-4 g-3 mb-4">
        {tiles.map((tile) => (
          <div className="col" key={tile.label}>
            <div className="card card-body h-100">
              <div className="small text-muted">{tile.label}</div>
              <div className="h4 mb-0">{tile.value}</div>
            </div>
          </div>
        ))}
      </div>
      {stats.data && (
        <div className="card card-body">
          <h2 className="h6">Orders by status</h2>
          <ul className="list-unstyled d-flex flex-wrap gap-4 mb-0">
            {ORDER_STATUSES.map((status) => (
              <li key={status}><StatusBadge status={status} /> {stats.data!.ordersByStatus[status] ?? 0}</li>
            ))}
          </ul>
        </div>
      )}
    </>
  );
}
