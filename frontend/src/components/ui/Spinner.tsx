import React from 'react';
import { Loader2 } from 'lucide-react';

export const Spinner: React.FC<{ className?: string; label?: string }> = ({ className = 'w-4 h-4', label }) => (
  <span role="status" className="inline-flex items-center gap-2">
    <Loader2 className={`${className} animate-spin`} aria-hidden />
    <span className={label ? 'text-sm' : 'sr-only'}>{label ?? 'Loading'}</span>
  </span>
);

export const PageLoader: React.FC<{ label?: string }> = ({ label = 'Loading…' }) => (
  <div className="min-h-[50vh] flex items-center justify-center text-slate-400">
    <Spinner className="w-6 h-6 text-blue-400" label={label} />
  </div>
);
