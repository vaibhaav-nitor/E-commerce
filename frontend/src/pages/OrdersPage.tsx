import { useState } from 'react';
import { Link } from 'react-router-dom';
import { orderApi } from '../api/endpoints';
import { EmptyState, ErrorAlert, Loading } from '../components/Feedback';
import { Pagination } from '../components/Pagination';
import { StatusBadge } from '../components/StatusBadge';
import { useAsync } from '../hooks/useAsync';
import { formatDate, formatMoney } from '../utils/format';

export function OrdersPage() {
  const [page, setPage] = useState(0);
  const orders = useAsync(() => orderApi.list({ page, size: 10 }), String(page));

  return (
    <>
      <h1 className="h4">My orders</h1>
      <ErrorAlert error={orders.error} onRetry={orders.reload} />
      {orders.loading && <Loading />}
      {!orders.loading && orders.data?.items.length === 0 && (
        <EmptyState title="You have not placed any orders yet">
          <Link to="/products">Start shopping</Link>
        </EmptyState>
      )}
      {!orders.loading && orders.data && orders.data.items.length > 0 && (
        <div className="table-responsive card">
          <table className="table align-middle mb-0">
            <thead><tr><th>Order</th><th>Placed</th><th>Status</th><th className="text-end">Total</th></tr></thead>
            <tbody>
              {orders.data.items.map((order) => (
                <tr key={order.id} data-testid="order-row">
                  <td><Link to={`/orders/${order.id}`}>{order.orderNumber}</Link></td>
                  <td>{formatDate(order.createdAt)}</td>
                  <td><StatusBadge status={order.status} /></td>
                  <td className="text-end">{formatMoney(order.total)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {orders.data && <Pagination page={page} totalPages={orders.data.totalPages} onChange={setPage} />}
    </>
  );
}
