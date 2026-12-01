import { useState } from 'react';
import { useParams } from 'react-router-dom';
import { toUiError, type UiError } from '../api/client';
import { orderApi, paymentApi } from '../api/endpoints';
import { useAuth } from '../auth/AuthContext';
import { ErrorAlert, Loading } from '../components/Feedback';
import { StatusBadge } from '../components/StatusBadge';
import { useAsync } from '../hooks/useAsync';
import { formatDate, formatMoney, humanise } from '../utils/format';

export function OrderDetailsPage() {
  const { id = '' } = useParams();
  const { user } = useAuth();
  const order = useAsync(() => orderApi.get(id), id);
  const ownerId = order.data?.userId;
  const payments = useAsync(
    () => paymentApi.byOrder(id, ownerId !== undefined && ownerId !== user?.id),
    `${id}:${order.data?.status}`,
  );
  const [error, setError] = useState<UiError | null>(null);
  const [busy, setBusy] = useState(false);

  const cancel = async () => {
    if (!window.confirm('Cancel this order?')) return;
    setBusy(true);
    setError(null);
    try {
      order.setData(await orderApi.cancel(id));
    } catch (failure) {
      setError(toUiError(failure));
    } finally {
      setBusy(false);
    }
  };

  if (order.loading && !order.data) return <Loading />;
  if (!order.data) return <ErrorAlert error={order.error} onRetry={order.reload} />;
  const data = order.data;
  const payment = payments.data?.items[0];
  const cancellable = data.status === 'PENDING_PAYMENT' || data.status === 'CONFIRMED';

  return (
    <>
      <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3">
        <h1 className="h4 mb-0">
          Order {data.orderNumber} <StatusBadge status={data.status} testId="order-status" />
        </h1>
        <div className="d-flex gap-2">
          <button type="button" className="btn btn-outline-secondary btn-sm" onClick={() => void order.reload()}>
            Refresh
          </button>
          {cancellable && (
            <button type="button" className="btn btn-outline-danger btn-sm" disabled={busy}
              onClick={() => void cancel()}>
              Cancel order
            </button>
          )}
        </div>
      </div>
      <ErrorAlert error={error} />
      <div className="row g-3">
        <div className="col-lg-8">
          <div className="table-responsive card mb-3">
            <table className="table mb-0">
              <thead><tr><th>Item</th><th>Qty</th><th className="text-end">Price</th><th className="text-end">Total</th></tr></thead>
              <tbody>
                {data.items.map((item) => (
                  <tr key={item.sku}>
                    <td>{item.productName}<div className="small text-muted">{item.sku}</div></td>
                    <td>{item.quantity}</td>
                    <td className="text-end">{formatMoney(item.unitPrice)}</td>
                    <td className="text-end">{formatMoney(item.lineTotal)}</td>
                  </tr>
                ))}
              </tbody>
              <tfoot>
                <tr><td colSpan={3} className="text-end">Shipping</td><td className="text-end">{formatMoney(data.shippingFee)}</td></tr>
                <tr><th colSpan={3} className="text-end">Total</th><th className="text-end">{formatMoney(data.total)}</th></tr>
              </tfoot>
            </table>
          </div>
          <div className="card card-body">
            <h2 className="h6">History</h2>
            <ol className="mb-0">
              {data.history.map((entry) => (
                <li key={`${entry.toStatus}-${entry.at}`}>
                  {humanise(entry.toStatus)} <span className="text-muted small">{formatDate(entry.at)}</span>
                  {entry.reason && <span className="small"> – {entry.reason}</span>}
                </li>
              ))}
            </ol>
          </div>
        </div>
        <div className="col-lg-4">
          <div className="card card-body mb-3">
            <h2 className="h6">Shipping to</h2>
            <address className="mb-0">
              {data.shippingAddress.recipient}<br />
              {data.shippingAddress.line1}<br />
              {data.shippingAddress.city} {data.shippingAddress.postalCode}, {data.shippingAddress.country}
            </address>
          </div>
          <div className="card card-body">
            <h2 className="h6">Payment</h2>
            <ErrorAlert error={payments.error} onRetry={payments.reload} />
            {payment ? (
              <>
                <div><StatusBadge status={payment.status} testId="payment-status" /> {formatMoney(payment.amount)}</div>
                {payment.refundedAmount > 0 && <div className="small">Refunded {formatMoney(payment.refundedAmount)}</div>}
                {payment.failureReason && <div className="small text-muted">{payment.failureReason}</div>}
              </>
            ) : (
              !payments.loading && !payments.error && <div className="small text-muted">No payment recorded yet.</div>
            )}
          </div>
        </div>
      </div>
    </>
  );
}
