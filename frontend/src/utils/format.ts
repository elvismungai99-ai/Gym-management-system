/** Display currency for prices (ISO 4217). Configure per deployment with VITE_CURRENCY, e.g. KES. */
const CURRENCY = (import.meta.env.VITE_CURRENCY as string | undefined) || 'KES';

const currencyFormatter = new Intl.NumberFormat(undefined, {
  style: 'currency',
  currency: CURRENCY,
  minimumFractionDigits: 0,
  maximumFractionDigits: 2,
});

export const formatCurrency = (amount: number | string | null | undefined): string => {
  const value = typeof amount === 'string' ? Number(amount) : amount ?? 0;
  return currencyFormatter.format(Number.isFinite(value) ? value : 0);
};

/** Formats an API timestamp as a local clock time; returns '' for missing/invalid values. */
export const formatTime = (value?: string | null): string => {
  if (!value) return '';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '' : date.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
};
