import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { toUiError, type UiError } from '../api/client';
import { orderApi } from '../api/endpoints';
import type { Order } from '../api/types';
import { ErrorAlert, Loading } from '../components/Feedback';
import { StatusBadge } from '../components/StatusBadge';
import { formatMoney } from '../utils/format';

const POLL_MS = 1000;
const MAX_POLLS = 60;

/** Payment is asynchronous, so this page polls until the order leaves PENDING_PAYMENT. */
export function PaymentResultPage() {
  const { orderId = '' } = useParams();
  const [order, setOrder] = useState<Order | null>(null);
  const [error, setError] = useState<UiError | null>(null);
  const [gaveUp, setGaveUp] = useState(false);
  const [round, setRound] = useState(0);

  useEffect(() => {
    let cancelled = false;
    let timer: ReturnType<typeof setTimeout>;
    let polls = 0;
    const poll = async () => {
      try {
        const latest = await orderApi.get(orderId);
        if (cancelled) return;
        setOrder(latest);
        setError(null);
        if (latest.status !== 'PENDING_PAYMENT') return;
      } catch (failure) {
        if (cancelled) return;
        setError(toUiError(failure));
      }
      if (++polls >= MAX_POLLS) setGaveUp(true);
      else timer = setTimeout(poll, POLL_MS);
    };
    setGaveUp(false);
    void poll();
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [orderId, round]);

  if (!order) return error ? <ErrorAlert error={error} onRetry={() => setRound(round + 1)} /> : <Loading />;

  const waiting = order.status === 'PENDING_PAYMENT';
  const cancelled = order.status === 'CANCELLED';
  return (
    <div className="row justify-content-center">
      <div className="col-md-8 col-lg-6 text-center card card-body py-5" data-testid="payment-result"
        aria-live="polite">
        <h1 className="h4">
          {waiting && 'Processing your payment…'}
          {cancelled && 'Payment unsuccessful'}
          {!waiting && !cancelled && 'Order confirmed'}
        </h1>
        {waiting && !gaveUp && <Loading label="Waiting for the payment result" />}
        {waiting && gaveUp && (
          <>
            <p>The payment is still pending. Your stock stays reserved until it resolves or the order expires.</p>
            <button type="button" className="btn btn-outline-primary" onClick={() => setRound(round + 1)}>
              Check again
            </button>
          </>
        )}
        <p className="mb-1">Order <strong>{order.orderNumber}</strong> · {formatMoney(order.total)}</p>
        <p><StatusBadge status={order.status} testId="order-status" /></p>
        {cancelled && (
          <p data-testid="cancellation-reason">
            The order was cancelled and reserved stock released. Reason: {order.cancellationReason}
          </p>
        )}
        <ErrorAlert error={error} />
        <div className="d-flex justify-content-center gap-2">
          <Link className="btn btn-primary" to={`/orders/${order.id}`}>View order</Link>
          <Link className="btn btn-outline-secondary" to="/products">Continue shopping</Link>
        </div>
      </div>
    </div>
  );
}
