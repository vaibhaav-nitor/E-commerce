export function formatMoney(amount: number | null | undefined, currency = 'USD') {
  if (amount === null || amount === undefined) return '—';
  return new Intl.NumberFormat('en-US', { style: 'currency', currency }).format(amount);
}

export function formatDate(iso: string) {
  return new Date(iso).toLocaleString();
}

export function humanise(value: string) {
  return value.charAt(0) + value.slice(1).toLowerCase().replace(/_/g, ' ');
}

/** HTML inputs give '' for "not provided"; the API expects null. */
export function orNull(value: string) {
  const trimmed = value.trim();
  return trimmed === '' ? null : trimmed;
}
