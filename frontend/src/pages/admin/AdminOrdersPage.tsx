import { useState } from 'react';
import { Link } from 'react-router-dom';
import { toUiError, type UiError } from '../../api/client';
import { orderApi } from '../../api/endpoints';
import { ORDER_STATUSES, type OrderStatus } from '../../api/types';
import { EmptyState, ErrorAlert, Loading } from '../../components/Feedback';
import { Pagination } from '../../components/Pagination';
import { StatusBadge } from '../../components/StatusBadge';
import { useAsync } from '../../hooks/useAsync';
import { formatDate, formatMoney, humanise } from '../../utils/format';

const NEXT: Partial<Record<OrderStatus, OrderStatus>> = {
  CONFIRMED: 'PROCESSING', PROCESSING: 'SHIPPED', SHIPPED: 'DELIVERED',
};
const CANCELLABLE: OrderStatus[] = ['PENDING_PAYMENT', 'CONFIRMED', 'PROCESSING'];

export function AdminOrdersPage() {
  const [page, setPage] = useState(0);
  const [status, setStatus] = useState<OrderStatus | ''>('');
  const orders = useAsync(() => orderApi.list({ all: true, status, page, size: 15 }), `${page}|${status}`);
  const [error, setError] = useState<UiError | null>(null);

  const run = async (action: () => Promise<unknown>) => {
    setError(null);
    try {
      await action();
      await orders.reload();
    } catch (failure) {
      setError(toUiError(failure));
    }
  };

  return (
    <>
      <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3">
        <h1 className="h4 mb-0">Orders</h1>
        <select className="form-select w-auto" aria-label="Order status" value={status}
          onChange={(e) => { setStatus(e.target.value as OrderStatus | ''); setPage(0); }}>
          <option value="">All statuses</option>
          {ORDER_STATUSES.map((s) => <option key={s} value={s}>{humanise(s)}</option>)}
        </select>
      </div>
      <ErrorAlert error={orders.error} onRetry={orders.reload} />
      <ErrorAlert error={error} />
      {orders.loading && !orders.data && <Loading />}
      {orders.data?.items.length === 0 && <EmptyState title="No orders found" />}
      {orders.data && orders.data.items.length > 0 && (
        <div className="table-responsive card">
          <table className="table align-middle mb-0">
            <thead><tr><th>Order</th><th>Placed</th><th>Status</th><th className="text-end">Total</th><th /></tr></thead>
            <tbody>
              {orders.data.items.map((order) => {
                const next = NEXT[order.status];
                return (
                  <tr key={order.id}>
                    <td><Link to={`/orders/${order.id}`}>{order.orderNumber}</Link></td>
                    <td>{formatDate(order.createdAt)}</td>
                    <td><StatusBadge status={order.status} /></td>
                    <td className="text-end">{formatMoney(order.total)}</td>
                    <td className="text-end text-nowrap">
                      {next && (
                        <button type="button" className="btn btn-sm btn-outline-primary me-1"
                          onClick={() => void run(() => orderApi.advance(order.id, next))}>
                          Mark {humanise(next).toLowerCase()}
                        </button>
                      )}
                      {CANCELLABLE.includes(order.status) && (
                        <button type="button" className="btn btn-sm btn-outline-danger"
                          onClick={() => {
                            if (window.confirm(`Cancel ${order.orderNumber}?`)) {
                              void run(() => orderApi.cancel(order.id));
                            }
                          }}>Cancel</button>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
      {orders.data && <Pagination page={page} totalPages={orders.data.totalPages} onChange={setPage} />}
    </>
  );
}
