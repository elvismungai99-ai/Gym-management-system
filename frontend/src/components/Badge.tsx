import React from 'react';
import { SubscriptionStatus } from '../types';

interface BadgeProps {
  status: SubscriptionStatus | string;
}

const STATUS_STYLES: Record<string, { label: string; className: string; dot: string; pulse?: boolean }> = {
  ACTIVE: { label: 'Active', className: 'bg-emerald-500/10 text-emerald-400 border-emerald-500/20', dot: 'bg-emerald-400', pulse: true },
  EXPIRING_SOON: { label: 'Expiring Soon', className: 'bg-amber-500/10 text-amber-400 border-amber-500/20', dot: 'bg-amber-400' },
  EXPIRED: { label: 'Expired', className: 'bg-rose-500/10 text-rose-400 border-rose-500/20', dot: 'bg-rose-400' },
  PAST_DUE: { label: 'Payment Due', className: 'bg-rose-500/10 text-rose-300 border-rose-500/20', dot: 'bg-rose-400' },
  FROZEN: { label: 'Frozen', className: 'bg-cyan-500/10 text-cyan-300 border-cyan-500/20', dot: 'bg-cyan-400' },
  CANCELLED: { label: 'Cancelled', className: 'bg-slate-500/10 text-slate-300 border-slate-500/20', dot: 'bg-slate-400' },
  NOT_STARTED: { label: 'Starts Soon', className: 'bg-indigo-500/10 text-indigo-300 border-indigo-500/20', dot: 'bg-indigo-400' },
  PENDING: { label: 'Pending', className: 'bg-indigo-500/10 text-indigo-300 border-indigo-500/20', dot: 'bg-indigo-400' },
  PENDING_APPROVAL: { label: 'Pending Authorization', className: 'bg-amber-500/10 text-amber-300 border-amber-500/20', dot: 'bg-amber-400', pulse: true },
  SUSPENDED: { label: 'Suspended', className: 'bg-rose-500/10 text-rose-400 border-rose-500/20', dot: 'bg-rose-400' },
  INACTIVE: { label: 'Inactive', className: 'bg-slate-500/10 text-slate-300 border-slate-500/20', dot: 'bg-slate-400' },
};

const FALLBACK = { label: 'No Plan', className: 'bg-slate-500/10 text-slate-400 border-slate-500/20', dot: 'bg-slate-500' };

export const statusLabel = (status: string): string => (STATUS_STYLES[status] ?? FALLBACK).label;

export const StatusBadge: React.FC<BadgeProps> = ({ status }) => {
  const style = STATUS_STYLES[status] ?? FALLBACK;
  return (
    <span className={`inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-semibold border ${style.className}`}>
      <span className={`w-1.5 h-1.5 rounded-full mr-1.5 ${style.dot} ${style.pulse ? 'animate-pulse' : ''}`} aria-hidden />
      {style.label}
    </span>
  );
};
