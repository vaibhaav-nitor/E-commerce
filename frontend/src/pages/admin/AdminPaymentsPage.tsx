import { useRef, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { newIdempotencyKey, toUiError, type UiError } from '../../api/client';
import { paymentApi } from '../../api/endpoints';
import type { Payment } from '../../api/types';
import { EmptyState, ErrorAlert, Loading } from '../../components/Feedback';
import { Pagination } from '../../components/Pagination';
import { StatusBadge } from '../../components/StatusBadge';
import { useAsync } from '../../hooks/useAsync';
import { formatMoney } from '../../utils/format';

/** Payment simulation controls and the refund process. */
export function AdminPaymentsPage() {
  const [page, setPage] = useState(0);
  const payments = useAsync(() => paymentApi.list(page), String(page));
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<UiError | null>(null);
  const [refunding, setRefunding] = useState<Payment | null>(null);

  const run = async (action: () => Promise<string>) => {
    setError(null);
    setMessage(null);
    try {
      setMessage(await action());
    } catch (failure) {
      setError(toUiError(failure));
    }
    await payments.reload();
  };

  const callback = (payment: Payment, outcome: 'SUCCESS' | 'FAILURE', deliveries: number) => run(async () => {
    const result = await paymentApi.simulateCallback(payment.id, outcome, deliveries);
    return `Callback deliveries: ${result.deliveries.join(', ')}`;
  });

  return (
    <>
      <div className="d-flex justify-content-between align-items-center mb-2">
        <h1 className="h4 mb-0">Payments & simulation</h1>
        <button type="button" className="btn btn-sm btn-outline-secondary" onClick={() => void payments.reload()}>
          Refresh
        </button>
      </div>
      <p className="small text-muted">
        To get a payment you can drive by hand, check out with the “Pending” simulation. Callbacks are signed
        by the mock gateway; “twice” shows duplicate-callback handling.
      </p>
      <ErrorAlert error={payments.error} onRetry={payments.reload} />
      <ErrorAlert error={error} />
      {message && <div className="alert alert-info" role="status">{message}</div>}
      {refunding && (
        <RefundForm payment={refunding} onClose={() => setRefunding(null)}
          onSubmit={(key, amount, simulation) => void run(async () => {
            const refund = await paymentApi.refund(refunding.id, key, amount, simulation);
            setRefunding(null);
            return `Refund ${refund.status.toLowerCase()}${refund.failureReason ? `: ${refund.failureReason}` : ''}`;
          })} />
      )}
      {payments.loading && !payments.data && <Loading />}
      {payments.data?.items.length === 0 && <EmptyState title="No payments yet" />}
      {payments.data && payments.data.items.length > 0 && (
        <div className="table-responsive card">
          <table className="table align-middle mb-0">
            <thead>
              <tr><th>Order</th><th>Simulation</th><th>Status</th><th className="text-end">Amount</th><th>Actions</th></tr>
            </thead>
            <tbody>
              {payments.data.items.map((p) => (
                <tr key={p.id} data-testid={`payment-${p.orderId}`}>
                  <td><Link to={`/orders/${p.orderId}`}>{p.orderId.slice(0, 8)}</Link></td>
                  <td>{p.simulation}</td>
                  <td>
                    <StatusBadge status={p.status} />
                    {p.failureReason && <div className="small text-muted">{p.failureReason}</div>}
                  </td>
                  <td className="text-end">
                    {formatMoney(p.amount)}
                    {p.refundedAmount > 0 && <div className="small">−{formatMoney(p.refundedAmount)}</div>}
                  </td>
                  <td className="text-nowrap">
                    {p.status === 'PENDING' && (
                      <div className="btn-group btn-group-sm">
                        <button type="button" className="btn btn-outline-success"
                          onClick={() => void callback(p, 'SUCCESS', 1)}>Approve</button>
                        <button type="button" className="btn btn-outline-danger"
                          onClick={() => void callback(p, 'FAILURE', 1)}>Decline</button>
                        <button type="button" className="btn btn-outline-secondary"
                          onClick={() => void callback(p, 'SUCCESS', 2)}>Approve twice</button>
                      </div>
                    )}
                    {p.status === 'AUTHORIZED' && (
                      <button type="button" className="btn btn-sm btn-outline-primary" onClick={() => void run(async () => {
                        await paymentApi.capture(p.id);
                        return 'Payment captured';
                      })}>Capture</button>
                    )}
                    {(p.status === 'CAPTURED' || p.status === 'PARTIALLY_REFUNDED') && (
                      <button type="button" className="btn btn-sm btn-outline-warning"
                        onClick={() => setRefunding(p)}>Refund</button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {payments.data && <Pagination page={page} totalPages={payments.data.totalPages} onChange={setPage} />}
    </>
  );
}

interface RefundProps {
  payment: Payment;
  onSubmit: (key: string, amount: number, simulation: 'SUCCESS' | 'FAILURE') => void;
  onClose: () => void;
}

function RefundForm({ payment, onSubmit, onClose }: RefundProps) {
  const remaining = (payment.amount - payment.refundedAmount).toFixed(2);
  const [amount, setAmount] = useState(remaining);
  const [simulation, setSimulation] = useState<'SUCCESS' | 'FAILURE'>('SUCCESS');
  // Resubmitting the same values reuses the key, so a double click cannot refund twice.
  const attempt = useRef<{ body: string; key: string } | null>(null);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    const body = `${payment.id}|${amount}|${simulation}`;
    if (attempt.current?.body !== body) attempt.current = { body, key: newIdempotencyKey() };
    onSubmit(attempt.current.key, Number(amount), simulation);
  };

  return (
    <form className="card card-body mb-3 border-warning" onSubmit={submit}>
      <h2 className="h6">Refund order {payment.orderId.slice(0, 8)} (up to {formatMoney(Number(remaining))})</h2>
      <div className="row g-2 align-items-end">
        <div className="col-md-3">
          <label className="form-label" htmlFor="refund-amount">Amount</label>
          <input id="refund-amount" type="number" step="0.01" min="0.01" max={remaining} required
            className="form-control" value={amount} onChange={(e) => setAmount(e.target.value)} />
        </div>
        <div className="col-md-3">
          <label className="form-label" htmlFor="refund-simulation">Gateway outcome</label>
          <select id="refund-simulation" className="form-select" value={simulation}
            onChange={(e) => setSimulation(e.target.value as 'SUCCESS' | 'FAILURE')}>
            <option value="SUCCESS">Success</option>
            <option value="FAILURE">Failure</option>
          </select>
        </div>
        <div className="col-auto d-flex gap-2">
          <button type="submit" className="btn btn-warning">Submit refund</button>
          <button type="button" className="btn btn-outline-secondary" onClick={onClose}>Close</button>
        </div>
      </div>
    </form>
  );
}
