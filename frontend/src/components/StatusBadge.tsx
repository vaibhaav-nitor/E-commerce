import { humanise } from '../utils/format';

const COLOURS: Record<string, string> = {
  CONFIRMED: 'success', DELIVERED: 'success', CAPTURED: 'success', COMPLETED: 'success', PUBLISHED: 'success',
  ACTIVE: 'success', AUTHORIZED: 'primary', PROCESSING: 'primary', SHIPPED: 'primary',
  PENDING_PAYMENT: 'warning', PENDING: 'warning', INITIATED: 'warning', PARTIALLY_REFUNDED: 'warning',
  DRAFT: 'secondary', CREATED: 'secondary', VOIDED: 'secondary', REFUNDED: 'info',
  CANCELLED: 'danger', FAILED: 'danger', ARCHIVED: 'dark',
};

export function StatusBadge({ status, testId }: { status: string; testId?: string }) {
  return (
    <span className={`badge text-bg-${COLOURS[status] ?? 'secondary'}`} data-testid={testId} data-status={status}>
      {humanise(status)}
    </span>
  );
}
