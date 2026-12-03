'use client';

import React, { useState } from 'react';
import { ArrowDownRight, ArrowUpRight, Radio, Wifi } from 'lucide-react';

/**
 * Pure SVG Sparkline (inspired by 21st.dev @isaiahbjork/app-dashboard-shell & @wrapcoders/admin-dashboard-cards).
 */
export function Sparkline({
  data,
  stroke = '#0D9488',
  className = 'h-9 w-24',
}: {
  data: number[];
  stroke?: string;
  className?: string;
}) {
  if (!data.length) return null;
  const max = Math.max(...data);
  const min = Math.min(...data);
  const span = max - min || 1;
  const w = 96;
  const h = 34;
  const pts = data.map((v, i) => {
    const x = (i / Math.max(1, data.length - 1)) * (w - 4) + 2;
    const y = h - 4 - ((v - min) / span) * (h - 8);
    return `${x.toFixed(1)},${y.toFixed(1)}`;
  });
  const areaPath = `M ${pts[0]} L ${pts.join(' L ')} L ${w - 2},${h} L 2,${h} Z`;
  const gradId = `spark-${stroke.replace('#', '')}-${data.length}`;

  return (
    <svg viewBox={`0 0 ${w} ${h}`} className={className} aria-hidden="true">
      <defs>
        <linearGradient id={gradId} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor={stroke} stopOpacity="0.22" />
          <stop offset="100%" stopColor={stroke} stopOpacity="0.0" />
        </linearGradient>
      </defs>
      <path d={areaPath} fill={`url(#${gradId})`} />
      <polyline
        fill="none"
        stroke={stroke}
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
        points={pts.join(' ')}
      />
    </svg>
  );
}

/**
 * Rich SaaS KPI Stat Card with top accent bar, delta pill, and inline sparkline.
 */
export function TrendKpiCard({
  label,
  value,
  deltaPercent,
  invertTrend = false,
  hint,
  spark,
  accent = 'teal',
  icon,
}: {
  label: string;
  value: string | number;
  deltaPercent: number;
  invertTrend?: boolean;
  hint: string;
  spark: number[];
  accent?: 'teal' | 'emerald' | 'amber' | 'danger';
  icon: React.ReactNode;
}) {
  const isPositiveGood = invertTrend ? deltaPercent <= 0 : deltaPercent >= 0;
  const accentStripe: Record<string, string> = {
    teal: 'bg-teal-600',
    emerald: 'bg-emerald-500',
    amber: 'bg-amber-500',
    danger: 'bg-red-500',
  };
  const strokeMap: Record<string, string> = {
    teal: '#0D9488',
    emerald: '#16A34A',
    amber: '#D97706',
    danger: '#DC2626',
  };

  return (
    <div className="relative overflow-hidden rounded-2xl border border-zinc-200 bg-white p-5 transition-colors hover:border-zinc-300">
      <div className={`absolute inset-x-0 top-0 h-1 ${accentStripe[accent]}`} aria-hidden="true" />
      <div className="flex items-start justify-between gap-2">
        <span className="text-xs font-semibold text-zinc-500">{label}</span>
        <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-zinc-100 text-zinc-700">
          {icon}
        </div>
      </div>

      <div className="mt-3 flex items-end justify-between gap-3">
        <div>
          <p className="font-display text-2xl font-bold tracking-tight text-zinc-950 tabular-nums sm:text-3xl">
            {value}
          </p>
          <div className="mt-2 flex items-center gap-1.5">
            <span
              className={`inline-flex items-center gap-0.5 rounded-full px-2 py-0.5 text-[11px] font-semibold tabular-nums ${
                isPositiveGood ? 'bg-emerald-50 text-emerald-700' : 'bg-red-50 text-red-700'
              }`}
            >
              {deltaPercent >= 0 ? (
                <ArrowUpRight className="h-3 w-3" aria-hidden="true" />
              ) : (
                <ArrowDownRight className="h-3 w-3" aria-hidden="true" />
              )}
              {deltaPercent > 0 ? `+${deltaPercent}%` : `${deltaPercent}%`}
            </span>
            <span className="text-[11px] text-zinc-400">{hint}</span>
          </div>
        </div>
        <Sparkline data={spark} stroke={strokeMap[accent]} />
      </div>
    </div>
  );
}

export interface AttendanceChartPoint {
  label: string;
  current: number;
  previous: number;
}

/**
 * Pure SVG Dual-Series Area Comparison Chart (Current vs Previous Period) with hover tooltip.
 */
export function AttendanceAreaChart({
  points,
  unit = 'giờ',
}: {
  points: AttendanceChartPoint[];
  unit?: string;
}) {
  const [hoveredIdx, setHoveredIdx] = useState<number | null>(null);
  const w = 560;
  const h = 200;
  const padX = 28;
  const padY = 20;
  const maxVal = Math.max(...points.flatMap((p) => [p.current, p.previous]), 1) * 1.15;

  const toCoords = (vals: number[]) =>
    vals.map((v, i) => ({
      x: padX + (i / Math.max(1, vals.length - 1)) * (w - padX * 2),
      y: h - padY - (v / maxVal) * (h - padY * 2),
    }));

  const curPts = toCoords(points.map((p) => p.current));
  const prevPts = toCoords(points.map((p) => p.previous));

  const buildSmooth = (pts: { x: number; y: number }[]) => {
    if (pts.length < 2) return '';
    let d = `M ${pts[0].x},${pts[0].y}`;
    for (let i = 0; i < pts.length - 1; i++) {
      const midX = (pts[i].x + pts[i + 1].x) / 2;
      d += ` C ${midX},${pts[i].y} ${midX},${pts[i + 1].y} ${pts[i + 1].x},${pts[i + 1].y}`;
    }
    return d;
  };

  const curPath = buildSmooth(curPts);
  const prevPath = buildSmooth(prevPts);
  const areaPath = `${curPath} L ${curPts[curPts.length - 1].x},${h - padY} L ${curPts[0].x},${h - padY} Z`;

  return (
    <div className="relative">
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2 text-xs">
        <div className="flex items-center gap-4">
          <span className="inline-flex items-center gap-1.5 font-semibold text-zinc-700">
            <span className="h-2.5 w-2.5 rounded-full bg-teal-600" aria-hidden="true" />
            Tuần này
          </span>
          <span className="inline-flex items-center gap-1.5 text-zinc-500">
            <span className="h-0.5 w-4 border-t-2 border-dashed border-zinc-400" aria-hidden="true" />
            Tuần trước
          </span>
        </div>
        {hoveredIdx !== null && points[hoveredIdx] && (
          <div className="rounded-lg border border-teal-200 bg-teal-50 px-2.5 py-1 text-xs font-semibold text-teal-900 tabular-nums">
            {points[hoveredIdx].label}: {points[hoveredIdx].current} {unit} (tuần trước:{' '}
            {points[hoveredIdx].previous} {unit})
          </div>
        )}
      </div>

      <svg viewBox={`0 0 ${w} ${h}`} className="h-52 w-full overflow-visible">
        <defs>
          <linearGradient id="saAreaGrad" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#0D9488" stopOpacity="0.24" />
            <stop offset="100%" stopColor="#0D9488" stopOpacity="0.01" />
          </linearGradient>
        </defs>

        {[0, 0.25, 0.5, 0.75, 1].map((t) => {
          const y = padY + t * (h - padY * 2);
          return (
            <line
              key={t}
              x1={padX}
              x2={w - padX}
              y1={y}
              y2={y}
              stroke="#F4F4F5"
              strokeWidth="1"
            />
          );
        })}

        <path d={areaPath} fill="url(#saAreaGrad)" />
        <path
          d={prevPath}
          fill="none"
          stroke="#A1A1AA"
          strokeWidth="1.75"
          strokeDasharray="4 4"
        />
        <path d={curPath} fill="none" stroke="#0D9488" strokeWidth="2.5" strokeLinecap="round" />

        {curPts.map((pt, i) => {
          const active = hoveredIdx === i;
          return (
            <g
              key={points[i].label}
              onMouseEnter={() => setHoveredIdx(i)}
              onMouseLeave={() => setHoveredIdx(null)}
              className="cursor-pointer"
            >
              {active && (
                <line
                  x1={pt.x}
                  x2={pt.x}
                  y1={padY}
                  y2={h - padY}
                  stroke="#99F6E4"
                  strokeWidth="1.5"
                />
              )}
              <circle
                cx={pt.x}
                cy={pt.y}
                r={active ? 5.5 : 3.5}
                fill={active ? '#0D9488' : '#FFFFFF'}
                stroke="#0D9488"
                strokeWidth="2.2"
              />
              <rect x={pt.x - 22} y={0} width={44} height={h} fill="transparent" />
              <text
                x={pt.x}
                y={h - 2}
                textAnchor="middle"
                className="fill-zinc-400 text-[10px] font-medium"
              >
                {points[i].label}
              </text>
            </g>
          );
        })}
      </svg>
    </div>
  );
}

export interface DonutSlice {
  label: string;
  value: number;
  color: string;
  subLabel: string;
}

/**
 * Pure SVG Interactive Donut Breakdown Chart (inspired by @wrapcoders/admin-dashboard-cards).
 */
export function ShiftDonutChart({
  slices,
  centerLabel,
  centerValue,
}: {
  slices: DonutSlice[];
  centerLabel: string;
  centerValue: string;
}) {
  const [activeIdx, setActiveIdx] = useState<number | null>(null);
  const total = slices.reduce((acc, s) => acc + s.value, 0) || 1;
  const r = 52;
  const c = 2 * Math.PI * r;
  let offset = 0;

  return (
    <div className="flex flex-col items-center gap-5 sm:flex-row sm:items-center">
      <div className="relative h-36 w-36 shrink-0">
        <svg viewBox="0 0 140 140" className="h-full w-full -rotate-90">
          {slices.map((slice, idx) => {
            const len = (slice.value / total) * c;
            const dashOffset = -offset;
            offset += len;
            const isSelected = activeIdx === idx;
            return (
              <circle
                key={slice.label}
                cx="70"
                cy="70"
                r={r}
                fill="none"
                stroke={slice.color}
                strokeWidth={isSelected ? 19 : 15}
                strokeDasharray={`${Math.max(0, len - 2)} ${c}`}
                strokeDashoffset={dashOffset}
                className="cursor-pointer transition-all duration-150"
                onMouseEnter={() => setActiveIdx(idx)}
                onMouseLeave={() => setActiveIdx(null)}
              />
            );
          })}
        </svg>
        <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center text-center">
          <span className="font-display text-lg font-bold text-zinc-950 tabular-nums">
            {activeIdx !== null ? `${Math.round((slices[activeIdx].value / total) * 100)}%` : centerValue}
          </span>
          <span className="max-w-[80px] truncate text-[10px] font-medium text-zinc-500">
            {activeIdx !== null ? slices[activeIdx].label : centerLabel}
          </span>
        </div>
      </div>

      <div className="w-full flex-1 space-y-2.5">
        {slices.map((slice, idx) => {
          const pct = Math.round((slice.value / total) * 100);
          return (
            <div
              key={slice.label}
              onMouseEnter={() => setActiveIdx(idx)}
              onMouseLeave={() => setActiveIdx(null)}
              className={`flex cursor-pointer items-center justify-between gap-2 rounded-lg px-2 py-1 text-xs transition-colors ${
                activeIdx === idx ? 'bg-zinc-100' : ''
              }`}
            >
              <div className="flex items-center gap-2 min-w-0">
                <span
                  className="h-2.5 w-2.5 shrink-0 rounded-full"
                  style={{ backgroundColor: slice.color }}
                  aria-hidden="true"
                />
                <div className="min-w-0">
                  <p className="truncate font-semibold text-zinc-800">{slice.label}</p>
                  <p className="truncate text-[11px] text-zinc-400">{slice.subLabel}</p>
                </div>
              </div>
              <span className="font-semibold text-zinc-900 tabular-nums">{pct}%</span>
            </div>
          );
        })}
      </div>
    </div>
  );
}

/**
 * Interactive Geofence & Wi-Fi Radar Preview for BranchesPanel.
 */
export function GeofenceRadarPreview({
  branchName,
  radiusMeters,
  wifiCount,
}: {
  branchName: string;
  radiusMeters: number;
  wifiCount: number;
}) {
  const ringScale = Math.min(1, Math.max(0.35, radiusMeters / 1000));
  return (
    <div className="relative overflow-hidden rounded-2xl border border-teal-200/80 bg-gradient-to-br from-teal-50 via-white to-zinc-50 p-5">
      <div className="flex items-center justify-between gap-2">
        <div>
          <p className="text-xs font-semibold text-teal-800">Mô phỏng vùng Geofence &amp; Sóng Wi-Fi</p>
          <p className="mt-0.5 text-[11px] text-zinc-500">{branchName}</p>
        </div>
        <span className="inline-flex items-center gap-1.5 rounded-full bg-white px-2.5 py-1 text-[11px] font-semibold text-teal-700 ring-1 ring-inset ring-teal-200 tabular-nums">
          <Radio className="h-3 w-3 text-teal-600" aria-hidden="true" />
          Bán kính {radiusMeters}m
        </span>
      </div>

      <div className="relative my-4 flex h-40 items-center justify-center">
        <div
          className="absolute rounded-full border border-dashed border-teal-300 bg-teal-500/5 transition-all duration-300"
          style={{ width: `${Math.round(148 * ringScale)}px`, height: `${Math.round(148 * ringScale)}px` }}
        />
        <div
          className="absolute rounded-full border border-teal-400/60 bg-teal-500/10 transition-all duration-300"
          style={{ width: `${Math.round(96 * ringScale)}px`, height: `${Math.round(96 * ringScale)}px` }}
        />
        <div className="relative z-10 flex h-11 w-11 items-center justify-center rounded-full bg-teal-600 text-white shadow-md ring-4 ring-teal-100">
          <Wifi className="h-5 w-5" aria-hidden="true" />
        </div>
      </div>

      <div className="flex items-center justify-between text-[11px] font-medium text-zinc-600">
        <span>Tâm chi nhánh đã khóa GPS</span>
        <span className="font-semibold text-teal-700">{wifiCount} bộ phát BSSID hợp lệ</span>
      </div>
    </div>
  );
}
