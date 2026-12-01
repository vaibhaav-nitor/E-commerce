import type { ReactNode } from 'react';
import type { UiError } from '../api/client';

export function Loading({ label = 'Loading…' }: { label?: string }) {
  return (
    <div className="d-flex align-items-center justify-content-center gap-2 py-5" role="status">
      <div className="spinner-border spinner-border-sm" aria-hidden="true" />
      <span>{label}</span>
    </div>
  );
}

export function ErrorAlert({ error, onRetry }: { error: UiError | null; onRetry?: () => void }) {
  if (!error) return null;
  return (
    <div className="alert alert-danger" role="alert" data-testid="error-alert" data-code={error.code}>
      <div className="d-flex justify-content-between align-items-start gap-3">
        <div>
          <strong>{error.message}</strong>
          {error.details.length > 0 && (
            <ul className="mb-0 mt-1">
              {error.details.map((detail) => (
                <li key={detail}>{detail}</li>
              ))}
            </ul>
          )}
          {error.correlationId && <div className="small mt-1">Reference: {error.correlationId}</div>}
        </div>
        {onRetry && (
          <button type="button" className="btn btn-sm btn-outline-danger" onClick={onRetry}>
            Retry
          </button>
        )}
      </div>
    </div>
  );
}

export function EmptyState({ title, children }: { title: string; children?: ReactNode }) {
  return (
    <div className="text-center bg-white border rounded-3 py-5 px-3" data-testid="empty-state">
      <h2 className="h5">{title}</h2>
      {children}
    </div>
  );
}
