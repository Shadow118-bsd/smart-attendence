import React from 'react';
import { AlertCircle, CheckCircle2, Info, Loader2, RefreshCw } from 'lucide-react';

export function Card({
  title,
  subtitle,
  action,
  children,
  className = '',
}: {
  title?: string;
  subtitle?: string;
  action?: React.ReactNode;
  children: React.ReactNode;
  className?: string;
}) {
  return (
    <section
      className={`rounded-2xl border border-zinc-200 bg-white p-5 sm:p-6 ${className}`}
    >
      {(title || subtitle || action) && (
        <div className="mb-5 flex flex-wrap items-start justify-between gap-3">
          <div className="min-w-0">
            {title && (
              <h2 className="font-display text-base font-semibold tracking-tight text-zinc-950 sm:text-lg">
                {title}
              </h2>
            )}
            {subtitle && (
              <p className="mt-1 text-sm text-zinc-500">{subtitle}</p>
            )}
          </div>
          {action && <div className="shrink-0">{action}</div>}
        </div>
      )}
      {children}
    </section>
  );
}

export function StatusBadge({
  label,
  tone = 'neutral',
}: {
  label: string;
  tone?: 'success' | 'warning' | 'danger' | 'neutral' | 'teal';
}) {
  const styles: Record<string, string> = {
    success: 'bg-emerald-50 text-emerald-700 ring-1 ring-inset ring-emerald-200/80',
    warning: 'bg-amber-50 text-amber-800 ring-1 ring-inset ring-amber-200/80',
    danger: 'bg-red-50 text-red-700 ring-1 ring-inset ring-red-200/80',
    teal: 'bg-teal-50 text-teal-700 ring-1 ring-inset ring-teal-200/80',
    neutral: 'bg-zinc-100 text-zinc-700 ring-1 ring-inset ring-zinc-200/80',
  };

  const dotStyles: Record<string, string> = {
    success: 'bg-emerald-500',
    warning: 'bg-amber-500',
    danger: 'bg-red-500',
    teal: 'bg-teal-600',
    neutral: 'bg-zinc-400',
  };

  return (
    <span
      className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-semibold ${styles[tone]}`}
    >
      <span className={`h-1.5 w-1.5 rounded-full ${dotStyles[tone]}`} aria-hidden="true" />
      {label}
    </span>
  );
}

export function StateNotice({
  kind,
  message,
  onRetry,
}: {
  kind: 'loading' | 'empty' | 'error' | 'success';
  message: string;
  onRetry?: () => void;
}) {
  if (kind === 'loading') {
    return (
      <div
        role="status"
        aria-busy="true"
        className="flex items-center gap-3 rounded-xl border border-zinc-200 bg-zinc-50 px-4 py-3.5 text-sm text-zinc-600"
      >
        <Loader2 className="h-4 w-4 animate-spin text-teal-600" aria-hidden="true" />
        <span>{message}</span>
      </div>
    );
  }

  if (kind === 'error') {
    return (
      <div
        role="alert"
        className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-red-200 bg-red-50 px-4 py-3.5 text-sm text-red-800"
      >
        <div className="flex items-center gap-2.5 min-w-0">
          <AlertCircle className="h-4 w-4 shrink-0 text-red-600" aria-hidden="true" />
          <span>{message}</span>
        </div>
        {onRetry && (
          <button
            type="button"
            onClick={onRetry}
            className="inline-flex cursor-pointer items-center gap-1.5 rounded-lg border border-red-200 bg-white px-3 py-1.5 text-xs font-semibold text-red-700 transition-colors hover:bg-red-50"
          >
            <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
            Thử lại
          </button>
        )}
      </div>
    );
  }

  if (kind === 'success') {
    return (
      <div
        role="status"
        aria-live="polite"
        className="flex items-center gap-2.5 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm font-medium text-emerald-800"
      >
        <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-600" aria-hidden="true" />
        <span>{message}</span>
      </div>
    );
  }

  return (
    <div
      role="status"
      className="flex flex-col items-center justify-center gap-2 rounded-xl border border-dashed border-zinc-200 bg-zinc-50/70 px-6 py-10 text-center text-sm text-zinc-500"
    >
      <Info className="h-5 w-5 text-zinc-400" aria-hidden="true" />
      <p className="max-w-md">{message}</p>
    </div>
  );
}

export function KpiCard({
  label,
  value,
  hint,
  icon,
  tone = 'default',
}: {
  label: string;
  value: string | number;
  hint?: string;
  icon: React.ReactNode;
  tone?: 'default' | 'teal' | 'warning' | 'danger';
}) {
  const cardTone: Record<string, string> = {
    default: 'border-zinc-200 bg-white',
    teal: 'border-teal-200/80 bg-teal-50/40',
    warning: 'border-amber-200/80 bg-amber-50/40',
    danger: 'border-red-200/80 bg-red-50/50',
  };
  const iconTone: Record<string, string> = {
    default: 'bg-zinc-100 text-zinc-700',
    teal: 'bg-teal-100/80 text-teal-700',
    warning: 'bg-amber-100/80 text-amber-700',
    danger: 'bg-red-100/80 text-red-700',
  };

  return (
    <div className={`rounded-2xl border p-4 sm:p-5 ${cardTone[tone]}`}>
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="text-xs font-medium text-zinc-500">{label}</p>
          <p className="mt-2 font-display text-2xl font-bold tracking-tight text-zinc-950 tabular-nums sm:text-3xl">
            {value}
          </p>
          {hint && <p className="mt-1 text-xs text-zinc-500">{hint}</p>}
        </div>
        <div className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-xl ${iconTone[tone]}`}>
          {icon}
        </div>
      </div>
    </div>
  );
}
