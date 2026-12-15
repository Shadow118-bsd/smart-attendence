'use client';

import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  BarChart3,
  Calendar,
  CheckCircle2,
  ClipboardCheck,
  History,
  Lock,
  Plus,
  RefreshCw,
  ShieldAlert,
  Store,
  TrendingUp,
} from 'lucide-react';
import {
  BranchDto,
  DailyRevenueDto,
  ManualAdjustmentAuditDto,
  RevenueChangeLogDto,
  RevenueEditRequestDto,
  RevenueSummaryDto,
  webAdminApi,
} from '../../shared/api/client';
import { Card, StateNotice, StatusBadge } from '../../shared/ui/Primitives';
import {
  formatLaborCostStatusLabel,
  formatRevenueActionLabel,
  formatRevenueStatusLabel,
  formatVnd,
} from '../../shared/utils/uxCopy';

interface RevenuePanelProps {
  token: string;
  userRole: string;
  branches: BranchDto[];
  selectedBranchId: string;
}

type Granularity = 'DAY' | 'WEEK' | 'QUARTER';

interface ChartBucket {
  key: string;
  label: string;
  detailTitle: string;
  totalRevenue: number;
  lockedRevenue: number;
  openRevenue: number;
  orderCount: number;
}

function toIsoDate(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

function defaultRangeFor(granularity: Granularity): { from: string; to: string } {
  const now = new Date();
  if (granularity === 'WEEK') {
    const start = new Date(now);
    start.setDate(start.getDate() - 49);
    const day = start.getDay();
    const diffToMon = day === 0 ? -6 : 1 - day;
    start.setDate(start.getDate() + diffToMon);
    return { from: toIsoDate(start), to: toIsoDate(now) };
  }
  if (granularity === 'QUARTER') {
    const y = now.getFullYear();
    return { from: `${y}-01-01`, to: `${y}-12-31` };
  }
  const start = new Date(now);
  start.setDate(start.getDate() - 29);
  return { from: toIsoDate(start), to: toIsoDate(now) };
}

function getIsoWeekInfo(isoDate: string): { year: number; week: number; monday: string; sunday: string } {
  const [y, m, d] = isoDate.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  const dayNum = dt.getUTCDay() || 7;
  const mondayDt = new Date(dt);
  mondayDt.setUTCDate(dt.getUTCDate() - dayNum + 1);
  const sundayDt = new Date(mondayDt);
  sundayDt.setUTCDate(mondayDt.getUTCDate() + 6);

  const thursday = new Date(mondayDt);
  thursday.setUTCDate(mondayDt.getUTCDate() + 3);
  const isoYear = thursday.getUTCFullYear();
  const yearStart = new Date(Date.UTC(isoYear, 0, 1));
  const week = Math.ceil(((thursday.getTime() - yearStart.getTime()) / 86400000 + 1) / 7);

  const fmtDm = (x: Date) =>
    `${String(x.getUTCDate()).padStart(2, '0')}/${String(x.getUTCMonth() + 1).padStart(2, '0')}`;
  return { year: isoYear, week, monday: fmtDm(mondayDt), sunday: fmtDm(sundayDt) };
}

function formatCompactVnd(amount: number): string {
  if (!amount || amount <= 0) return '0';
  if (amount >= 1_000_000_000) {
    return `${(amount / 1_000_000_000).toFixed(1).replace(/\.0$/, '')}tỷ`;
  }
  if (amount >= 1_000_000) {
    return `${(amount / 1_000_000).toFixed(1).replace(/\.0$/, '')}tr`;
  }
  if (amount >= 1_000) {
    return `${Math.round(amount / 1_000)}k`;
  }
  return String(Math.round(amount));
}

function aggregateSeries(
  series: RevenueSummaryDto['dailySeries'],
  granularity: Granularity,
  fromDate: string,
  toDate: string
): ChartBucket[] {
  const map = new Map<string, ChartBucket>();

  if (granularity === 'QUARTER' && fromDate && toDate && fromDate <= toDate) {
    const [sy, sm] = fromDate.split('-').map(Number);
    const [ey, em] = toDate.split('-').map(Number);
    let y = sy;
    let q = Math.floor((sm - 1) / 3) + 1;
    const endQ = Math.floor((em - 1) / 3) + 1;
    let guard = 0;
    while ((y < ey || (y === ey && q <= endQ)) && guard < 20) {
      const key = `${y}-Q${q}`;
      map.set(key, {
        key,
        label: `Q${q}/${String(y).slice(-2)}`,
        detailTitle: `Quý ${q}/${y}`,
        totalRevenue: 0,
        lockedRevenue: 0,
        openRevenue: 0,
        orderCount: 0,
      });
      q++;
      if (q > 4) {
        q = 1;
        y++;
      }
      guard++;
    }
  }

  const sorted = [...series].sort((a, b) => a.date.localeCompare(b.date));
  for (const p of sorted) {
    if (!p.date) continue;
    let key: string;
    let label: string;
    let detailTitle: string;

    if (granularity === 'WEEK') {
      const info = getIsoWeekInfo(p.date);
      key = `${info.year}-W${String(info.week).padStart(2, '0')}`;
      label = `T${info.week} (${info.monday})`;
      detailTitle = `Tuần ${info.week} (${info.monday} – ${info.sunday})`;
    } else if (granularity === 'QUARTER') {
      const [y, m] = p.date.split('-').map(Number);
      const q = Math.floor((m - 1) / 3) + 1;
      key = `${y}-Q${q}`;
      label = `Q${q}/${String(y).slice(-2)}`;
      detailTitle = `Quý ${q}/${y}`;
    } else {
      const [y, m, d] = p.date.split('-');
      key = p.date;
      label = `${d}/${m}`;
      detailTitle = `Ngày ${d}/${m}/${y}`;
    }

    const existing = map.get(key) || {
      key,
      label,
      detailTitle,
      totalRevenue: 0,
      lockedRevenue: 0,
      openRevenue: 0,
      orderCount: 0,
    };
    existing.totalRevenue += Number(p.totalRevenue) || 0;
    existing.lockedRevenue += Number(p.lockedRevenue) || 0;
    existing.openRevenue += Number(p.openRevenue) || 0;
    existing.orderCount += Number(p.orderCount) || 0;
    map.set(key, existing);
  }

  return Array.from(map.values());
}

function formatEditRequestStatusLabel(status: string): string {
  if (status === 'APPROVED') return 'Đã phê duyệt';
  if (status === 'REJECTED') return 'Đã từ chối';
  return 'Chờ Chủ duyệt';
}

export function RevenuePanel({ token, userRole, branches, selectedBranchId }: RevenuePanelProps) {
  const upperRole = userRole.toUpperCase();
  const canInputRevenue = upperRole === 'ACCOUNTANT';
  const canApproveLocked = upperRole === 'OWNER' || upperRole === 'ADMIN';
  const canViewLaborCost = upperRole === 'OWNER' || upperRole === 'ADMIN';

  const [granularity, setGranularity] = useState<Granularity>('DAY');
  const initialRange = useMemo(() => defaultRangeFor('DAY'), []);
  const [fromDate, setFromDate] = useState(initialRange.from);
  const [toDate, setToDate] = useState(initialRange.to);
  const fromInputRef = useRef<HTMLInputElement | null>(null);
  const toInputRef = useRef<HTMLInputElement | null>(null);
  const formDateRef = useRef<HTMLInputElement | null>(null);

  const [summary, setSummary] = useState<RevenueSummaryDto | null>(null);
  const [editRequests, setEditRequests] = useState<RevenueEditRequestDto[]>([]);
  const [manualAdjustments, setManualAdjustments] = useState<ManualAdjustmentAuditDto[]>([]);
  const [selectedBucketKey, setSelectedBucketKey] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  // Upsert form (ACCOUNTANT only)
  const [formBranchId, setFormBranchId] = useState(
    selectedBranchId !== 'ALL' ? selectedBranchId : branches[0]?.id || ''
  );
  const [formDate, setFormDate] = useState(toIsoDate(new Date()));
  const [formRevenue, setFormRevenue] = useState('12500000');
  const [formOrders, setFormOrders] = useState('185');
  const [formNote, setFormNote] = useState('');
  const [submitting, setSubmitting] = useState(false);

  // Request edit modal state (ACCOUNTANT only)
  const [editTarget, setEditTarget] = useState<DailyRevenueDto | null>(null);
  const [proposedRevenue, setProposedRevenue] = useState('');
  const [proposedOrders, setProposedOrders] = useState('0');
  const [editReason, setEditReason] = useState('');

  // History viewer state
  const [historyTarget, setHistoryTarget] = useState<DailyRevenueDto | null>(null);
  const [historyRows, setHistoryRows] = useState<RevenueChangeLogDto[]>([]);

  useEffect(() => {
    if (selectedBranchId !== 'ALL') {
      setFormBranchId(selectedBranchId);
    } else if (branches.length > 0 && !branches.some((b) => b.id === formBranchId)) {
      setFormBranchId(branches[0].id);
    }
  }, [selectedBranchId, branches, formBranchId]);

  const handleGranularityChange = (next: Granularity) => {
    setGranularity(next);
    const range = defaultRangeFor(next);
    setFromDate(range.from);
    setToDate(range.to);
    setSelectedBucketKey(null);
  };

  const triggerDatePicker = (ref: React.RefObject<HTMLInputElement | null>) => {
    const el = ref.current;
    if (!el) return;
    el.focus();
    const withPicker = el as HTMLInputElement & { showPicker?: () => void };
    if (typeof withPicker.showPicker === 'function') {
      try {
        withPicker.showPicker();
      } catch {
        // Fallback already focused
      }
    }
  };

  const loadData = useCallback(
    async (signal?: AbortSignal) => {
      if (fromDate > toDate) {
        setError('Từ ngày không được sau Đến ngày.');
        return;
      }
      setLoading(true);
      setError(null);
      try {
        const [sum, reqs, adjs] = await Promise.all([
          webAdminApi.getRevenueSummary(token, fromDate, toDate, selectedBranchId, signal),
          webAdminApi.getRevenueEditRequests(token, undefined, signal).catch(() => []),
          webAdminApi.getManualAdjustments(token, selectedBranchId, signal).catch(() => []),
        ]);
        setSummary(sum);
        setEditRequests(reqs);
        setManualAdjustments(adjs);
      } catch (err) {
        if ((err as Error).name !== 'AbortError') {
          setError(err instanceof Error ? err.message : 'Không thể tải báo cáo doanh thu.');
        }
      } finally {
        setLoading(false);
      }
    },
    [token, fromDate, toDate, selectedBranchId]
  );

  useEffect(() => {
    const controller = new AbortController();
    loadData(controller.signal);
    return () => controller.abort();
  }, [loadData]);

  const chartBuckets = useMemo(() => {
    if (!summary) return [];
    return aggregateSeries(summary.dailySeries || [], granularity, fromDate, toDate);
  }, [summary, granularity, fromDate, toDate]);

  const maxBucketValue = useMemo(() => {
    const raw = chartBuckets.reduce((m, b) => Math.max(m, b.totalRevenue), 0);
    return raw > 0 ? raw : 1;
  }, [chartBuckets]);

  const activeBucket = useMemo(() => {
    if (chartBuckets.length === 0) return null;
    if (selectedBucketKey) {
      const found = chartBuckets.find((b) => b.key === selectedBucketKey);
      if (found) return found;
    }
    return chartBuckets[chartBuckets.length - 1];
  }, [chartBuckets, selectedBucketKey]);

  const handleSaveRevenue = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!canInputRevenue || !formBranchId) return;
    setSubmitting(true);
    setError(null);
    setFeedback(null);
    try {
      await webAdminApi.upsertRevenue(token, {
        branchId: formBranchId,
        revenueDate: formDate,
        totalRevenue: Number(formRevenue),
        orderCount: Number(formOrders) || 0,
        note: formNote.trim() || undefined,
      });
      setFeedback(`Đã lưu doanh thu ngày ${formDate}.`);
      setFormNote('');
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể lưu doanh thu.');
    } finally {
      setSubmitting(false);
    }
  };

  const handleLock = async (row: DailyRevenueDto) => {
    if (!canInputRevenue) return;
    setError(null);
    setFeedback(null);
    try {
      await webAdminApi.lockRevenue(token, row.id, row.version);
      setFeedback(`Đã chốt khóa doanh thu ${row.branchName} ngày ${row.revenueDate}.`);
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể chốt khóa doanh thu.');
    }
  };

  const handleSubmitEditRequest = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!canInputRevenue || !editTarget) return;
    setError(null);
    setFeedback(null);
    try {
      await webAdminApi.requestEditRevenue(token, editTarget.id, {
        proposedRevenue: Number(proposedRevenue),
        proposedOrderCount: Number(proposedOrders) || 0,
        reason: editReason.trim(),
      });
      setFeedback('Đã gửi yêu cầu sửa doanh thu đã khóa kèm lý do lên Chủ hệ thống.');
      setEditTarget(null);
      setEditReason('');
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể gửi yêu cầu điều chỉnh.');
    }
  };

  const handleDecideEditRequest = async (
    req: RevenueEditRequestDto,
    decision: 'APPROVE' | 'REJECT'
  ) => {
    setError(null);
    setFeedback(null);
    try {
      await webAdminApi.decideRevenueEditRequest(token, req.id, {
        decision,
        expectedVersion: req.version,
        decisionNote:
          decision === 'APPROVE' ? 'Chủ hệ thống đã đối soát và phê duyệt' : 'Từ chối điều chỉnh',
      });
      setFeedback(
        decision === 'APPROVE'
          ? `Đã phê duyệt điều chỉnh doanh thu ${req.branchName} ngày ${req.revenueDate}.`
          : `Đã từ chối yêu cầu điều chỉnh doanh thu.`
      );
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể xử lý yêu cầu.');
    }
  };

  const handleViewHistory = async (row: DailyRevenueDto) => {
    setHistoryTarget(row);
    try {
      const logs = await webAdminApi.getRevenueHistory(token, row.id);
      setHistoryRows(logs);
    } catch {
      setHistoryRows([]);
    }
  };

  const handleCheckOverdue = async () => {
    setError(null);
    setFeedback(null);
    try {
      const res = await webAdminApi.checkOverdueRevenues(token);
      setFeedback(
        `Đã quét cảnh báo chậm chốt: phát mới ${res.alertsTriggered} thông báo, tổng ${res.overdueEntries.length} ngày chưa chốt quá hạn (3–7 ngày).`
      );
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể chạy kiểm tra chậm chốt.');
    }
  };

  const laborTone =
    summary?.laborCostStatus === 'HIGH'
      ? 'danger'
      : summary?.laborCostStatus === 'WARNING'
        ? 'warning'
        : 'success';

  return (
    <div className="space-y-6">
      {error && <StateNotice kind="error" message={error} />}
      {feedback && <StateNotice kind="success" message={feedback} />}

      {/* Granularity + Custom Date Range (with Calendar Picker Icon) + Overdue Check Toolbar */}
      <div className="flex flex-wrap items-end justify-between gap-4 rounded-2xl border border-zinc-200 bg-white p-4">
        <div className="flex flex-wrap items-end gap-4">
          <div>
            <p className="mb-1 text-[11px] font-semibold text-zinc-500">Chế độ xem biểu đồ</p>
            <div className="inline-flex rounded-xl bg-zinc-100 p-1">
              {(
                [
                  ['DAY', 'Theo ngày'],
                  ['WEEK', 'Theo tuần'],
                  ['QUARTER', 'Theo quý'],
                ] as const
              ).map(([mode, label]) => (
                <button
                  key={mode}
                  type="button"
                  onClick={() => handleGranularityChange(mode)}
                  className={`cursor-pointer rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                    granularity === mode
                      ? 'bg-white text-zinc-950 shadow-sm'
                      : 'text-zinc-600 hover:text-zinc-900'
                  }`}
                >
                  {label}
                </button>
              ))}
            </div>
          </div>

          <div>
            <label htmlFor="rev-from" className="block text-[11px] font-semibold text-zinc-500">
              Từ ngày
            </label>
            <div className="mt-1 flex items-center gap-1">
              <input
                ref={fromInputRef}
                id="rev-from"
                type="date"
                value={fromDate}
                onChange={(e) => setFromDate(e.target.value)}
                className="rounded-lg border border-zinc-200 px-2.5 py-1.5 text-xs font-medium text-zinc-900"
              />
              <button
                type="button"
                onClick={() => triggerDatePicker(fromInputRef)}
                title="Mở lịch chọn Từ ngày"
                aria-label="Mở lịch chọn Từ ngày"
                className="inline-flex h-8 w-8 cursor-pointer items-center justify-center rounded-lg border border-teal-200 bg-teal-50 text-teal-700 hover:bg-teal-100"
              >
                <Calendar className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            </div>
          </div>

          <div>
            <label htmlFor="rev-to" className="block text-[11px] font-semibold text-zinc-500">
              Đến ngày
            </label>
            <div className="mt-1 flex items-center gap-1">
              <input
                ref={toInputRef}
                id="rev-to"
                type="date"
                value={toDate}
                onChange={(e) => setToDate(e.target.value)}
                className="rounded-lg border border-zinc-200 px-2.5 py-1.5 text-xs font-medium text-zinc-900"
              />
              <button
                type="button"
                onClick={() => triggerDatePicker(toInputRef)}
                title="Mở lịch chọn Đến ngày"
                aria-label="Mở lịch chọn Đến ngày"
                className="inline-flex h-8 w-8 cursor-pointer items-center justify-center rounded-lg border border-teal-200 bg-teal-50 text-teal-700 hover:bg-teal-100"
              >
                <Calendar className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            </div>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={handleCheckOverdue}
            className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl border border-amber-300 bg-amber-50 px-3 py-2 text-xs font-semibold text-amber-900 hover:bg-amber-100"
          >
            <AlertTriangle className="h-3.5 w-3.5" aria-hidden="true" />
            Quét cảnh báo 3–7 ngày
          </button>
          <button
            type="button"
            onClick={() => loadData()}
            className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl border border-zinc-200 bg-white px-3 py-2 text-xs font-semibold text-zinc-700 hover:bg-zinc-50"
          >
            <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
            Làm mới
          </button>
        </div>
      </div>

      {/* Main Content */}
      {loading && !summary ? (
        <StateNotice kind="loading" message="Đang tải biểu đồ và báo cáo doanh thu..." />
      ) : summary ? (
        <>
          {/* Interactive Revenue Bar Chart (Day / Week / Quarter) */}
          <Card className="p-5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <BarChart3 className="h-4 w-4 text-teal-600" aria-hidden="true" />
                <h2 className="font-display text-base font-bold text-zinc-950">
                  Biểu đồ chi tiết doanh thu (
                  {granularity === 'QUARTER'
                    ? 'Theo quý'
                    : granularity === 'WEEK'
                      ? 'Theo tuần'
                      : 'Theo ngày'}
                  )
                </h2>
              </div>
              <div className="flex items-center gap-4 text-xs text-zinc-500">
                <span className="inline-flex items-center gap-1.5">
                  <span className="h-2.5 w-2.5 rounded-sm bg-teal-600" />
                  Đã chốt khóa
                </span>
                <span className="inline-flex items-center gap-1.5">
                  <span className="h-2.5 w-2.5 rounded-sm bg-amber-400" />
                  Đang mở
                </span>
              </div>
            </div>

            {chartBuckets.length === 0 ? (
              <p className="mt-6 py-8 text-center text-xs text-zinc-500">
                Chưa có dữ liệu doanh thu trong khoảng {fromDate} đến {toDate}.
              </p>
            ) : (
              <>
                <div className="mt-5 overflow-x-auto pb-2">
                  <div
                    className="flex items-end gap-3 border-b border-zinc-200 px-2 pb-2 pt-6"
                    style={{ minWidth: `${Math.max(chartBuckets.length * 72, 320)}px`, height: '240px' }}
                  >
                    {chartBuckets.map((b) => {
                      const totalPct = Math.round((b.totalRevenue / maxBucketValue) * 100);
                      const lockedPct =
                        b.totalRevenue > 0 ? Math.round((b.lockedRevenue / b.totalRevenue) * 100) : 0;
                      const openPct = 100 - lockedPct;
                      const isSelected = activeBucket?.key === b.key;

                      return (
                        <button
                          key={b.key}
                          type="button"
                          onClick={() => setSelectedBucketKey(b.key)}
                          className="group flex h-full flex-1 cursor-pointer flex-col items-center justify-end gap-1.5 focus:outline-none"
                        >
                          <span className="text-[11px] font-bold tabular-nums text-teal-800">
                            {b.totalRevenue > 0 ? formatCompactVnd(b.totalRevenue) : '0'}
                          </span>
                          <div
                            className={`flex w-10 flex-col justify-end overflow-hidden rounded-t-lg transition-all ${
                              isSelected ? 'ring-2 ring-teal-700 ring-offset-1' : 'group-hover:opacity-90'
                            }`}
                            style={{
                              height: b.totalRevenue > 0 ? `${Math.max(totalPct, 6)}%` : '3px',
                              backgroundColor: b.totalRevenue > 0 ? undefined : '#e4e4e7',
                            }}
                          >
                            {b.openRevenue > 0 && (
                              <div
                                className="w-full bg-amber-400"
                                style={{ height: `${openPct}%` }}
                                title={`Đang mở: ${formatVnd(b.openRevenue)}`}
                              />
                            )}
                            {b.lockedRevenue > 0 && (
                              <div
                                className="w-full bg-teal-600"
                                style={{ height: `${lockedPct}%` }}
                                title={`Đã khóa: ${formatVnd(b.lockedRevenue)}`}
                              />
                            )}
                          </div>
                          <span
                            className={`text-[11px] font-medium ${
                              isSelected ? 'font-bold text-zinc-950' : 'text-zinc-500'
                            }`}
                          >
                            {b.label}
                          </span>
                        </button>
                      );
                    })}
                  </div>
                </div>

                {activeBucket && (
                  <div className="mt-3 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-teal-200 bg-teal-50/70 px-4 py-2.5 text-xs text-teal-950">
                    <span className="font-bold">{activeBucket.detailTitle}</span>
                    <span>
                      Tổng: <strong>{formatVnd(activeBucket.totalRevenue)}</strong> · Đã khóa:{' '}
                      <strong>{formatVnd(activeBucket.lockedRevenue)}</strong> · Đang mở:{' '}
                      <strong>{formatVnd(activeBucket.openRevenue)}</strong> · {activeBucket.orderCount} đơn
                    </span>
                  </div>
                )}
              </>
            )}
          </Card>

          {/* Top KPI Cards (OWNER sees Revenue + Labor Cost %; ACCOUNTANT sees Revenue ONLY) */}
          <div
            className={`grid grid-cols-1 gap-4 sm:grid-cols-2 ${
              canViewLaborCost ? 'lg:grid-cols-4' : 'lg:grid-cols-2'
            }`}
          >
            <Card className="p-4">
              <p className="text-xs font-semibold text-zinc-500">Tổng doanh thu kỳ chọn</p>
              <p className="mt-2 font-display text-2xl font-bold text-teal-700">
                {formatVnd(summary.totalRevenue)}
              </p>
              <p className="mt-1 text-xs text-zinc-500">
                {summary.totalOrders} đơn • Khóa: {summary.lockedCount} · Mở: {summary.openCount}
              </p>
            </Card>
            <Card className="p-4">
              <p className="text-xs font-semibold text-zinc-500">Doanh thu đã chốt khóa</p>
              <p className="mt-2 font-display text-2xl font-bold text-zinc-950">
                {formatVnd(summary.lockedRevenue)}
              </p>
              <p className="mt-1 text-xs text-zinc-500">
                Đang mở: {formatVnd(summary.openRevenue)}
              </p>
            </Card>
            {canViewLaborCost && (
              <>
                <Card className="p-4">
                  <p className="text-xs font-semibold text-zinc-500">Quỹ lương thực tế</p>
                  <p className="mt-2 font-display text-2xl font-bold text-zinc-950">
                    {formatVnd(summary.totalPayrollCost)}
                  </p>
                  <p className="mt-1 text-xs text-zinc-500">Đồng bộ trực tiếp từ bảng lương kỳ</p>
                </Card>
                <Card className="p-4">
                  <div className="flex items-center justify-between">
                    <p className="text-xs font-semibold text-zinc-500">Tỷ lệ Labor Cost %</p>
                    <StatusBadge
                      label={formatLaborCostStatusLabel(summary.laborCostStatus)}
                      tone={laborTone}
                    />
                  </div>
                  <p className="mt-2 font-display text-2xl font-bold text-zinc-950">
                    {summary.laborCostPercent !== null ? `${summary.laborCostPercent}%` : '—'}
                  </p>
                  <p className="mt-1 text-xs text-zinc-500">Quỹ lương / Tổng doanh thu</p>
                </Card>
              </>
            )}
          </div>

          {summary.overdueAlerts.length > 0 && (
            <div className="rounded-2xl border border-red-200 bg-red-50/80 p-4">
              <div className="flex items-center gap-2 text-sm font-bold text-red-900">
                <ShieldAlert className="h-4 w-4 text-red-600" aria-hidden="true" />
                Cảnh báo chậm chốt khóa doanh thu ({summary.overdueAlerts.length} ngày)
              </div>
              <ul className="mt-2 space-y-1 text-xs text-red-800">
                {summary.overdueAlerts.map((a) => (
                  <li key={a.revenueId}>
                    • {a.message} — {formatVnd(a.totalRevenue)}
                  </li>
                ))}
              </ul>
            </div>
          )}

          {/* Branch Breakdown */}
          <Card className="p-5">
            <div className="flex items-center gap-2">
              <Store className="h-4 w-4 text-teal-600" aria-hidden="true" />
              <h2 className="font-display text-base font-bold text-zinc-950">
                {canViewLaborCost
                  ? 'Chi tiết chi nhánh & Nhân sự (Họ tên - Chức danh)'
                  : 'Doanh thu chi tiết theo chi nhánh'}
              </h2>
            </div>
            <div className="mt-4 grid grid-cols-1 gap-4 lg:grid-cols-2">
              {summary.branches.map((b) => (
                <div
                  key={b.branchId}
                  className="rounded-xl border border-zinc-200 bg-zinc-50/70 p-4"
                >
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <p className="font-semibold text-zinc-950">{b.branchName}</p>
                      <p className="text-xs text-zinc-500">
                        {b.address || 'Chưa cập nhật địa chỉ'} · Đóng cửa: {b.closingTime || '22:00'}
                      </p>
                    </div>
                    {canViewLaborCost && (
                      <StatusBadge
                        label={b.laborCostPercent !== null ? `LC ${b.laborCostPercent}%` : 'Chưa có DT'}
                        tone={
                          b.laborCostStatus === 'HIGH'
                            ? 'danger'
                            : b.laborCostStatus === 'WARNING'
                              ? 'warning'
                              : 'success'
                        }
                      />
                    )}
                  </div>
                  <div className="mt-3 grid grid-cols-3 gap-2 rounded-lg bg-white p-2.5 text-xs">
                    <div>
                      <p className="text-zinc-500">Tổng doanh thu</p>
                      <p className="font-bold text-teal-700">{formatVnd(b.totalRevenue)}</p>
                    </div>
                    {canViewLaborCost ? (
                      <>
                        <div>
                          <p className="text-zinc-500">Quỹ lương</p>
                          <p className="font-bold text-zinc-900">{formatVnd(b.payrollCost)}</p>
                        </div>
                        <div>
                          <p className="text-zinc-500">Nhân sự</p>
                          <p className="font-bold text-zinc-900">{b.staffCount} người</p>
                        </div>
                      </>
                    ) : (
                      <>
                        <div>
                          <p className="text-zinc-500">Đã khóa sổ</p>
                          <p className="font-bold text-zinc-900">{formatVnd(b.lockedRevenue)}</p>
                        </div>
                        <div>
                          <p className="text-zinc-500">Số đơn hàng</p>
                          <p className="font-bold text-zinc-900">{b.orderCount} đơn</p>
                        </div>
                      </>
                    )}
                  </div>
                  {canViewLaborCost && (
                    <div className="mt-3 flex flex-wrap gap-1.5">
                      {b.staff.map((st) => (
                        <span
                          key={st.id}
                          className="rounded-lg border border-zinc-200 bg-white px-2.5 py-1 text-xs font-medium text-zinc-700"
                        >
                          {st.displayNameWithTitle}
                          {st.hourlyRate ? ` (${formatVnd(st.hourlyRate)}/h)` : ''}
                        </span>
                      ))}
                    </div>
                  )}
                </div>
              ))}
            </div>
          </Card>

          {/* Enter Daily Revenue (ACCOUNTANT ONLY) + Daily Ledger */}
          <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
            {canInputRevenue && (
              <Card className="p-5 lg:col-span-4">
                <div className="flex items-center gap-2">
                  <Plus className="h-4 w-4 text-teal-600" aria-hidden="true" />
                  <h2 className="font-display text-base font-bold text-zinc-950">
                    Nhập doanh thu ngày
                  </h2>
                </div>
                <form onSubmit={handleSaveRevenue} className="mt-4 space-y-3">
                  <div>
                    <label htmlFor="rev-branch" className="block text-xs font-semibold text-zinc-700">
                      Chi nhánh
                    </label>
                    <select
                      id="rev-branch"
                      value={formBranchId}
                      onChange={(e) => setFormBranchId(e.target.value)}
                      className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50 px-3 py-2 text-sm"
                    >
                      {branches.map((b) => (
                        <option key={b.id} value={b.id}>
                          {b.name}
                        </option>
                      ))}
                    </select>
                  </div>
                  <div>
                    <label htmlFor="rev-date" className="block text-xs font-semibold text-zinc-700">
                      Ngày doanh thu
                    </label>
                    <div className="mt-1 flex items-center gap-1.5">
                      <input
                        ref={formDateRef}
                        id="rev-date"
                        type="date"
                        required
                        value={formDate}
                        onChange={(e) => setFormDate(e.target.value)}
                        className="block w-full rounded-xl border border-zinc-200 bg-zinc-50 px-3 py-2 text-sm"
                      />
                      <button
                        type="button"
                        onClick={() => triggerDatePicker(formDateRef)}
                        aria-label="Chọn ngày doanh thu trên lịch"
                        className="inline-flex h-10 w-10 shrink-0 cursor-pointer items-center justify-center rounded-xl border border-teal-200 bg-teal-50 text-teal-700 hover:bg-teal-100"
                      >
                        <Calendar className="h-4 w-4" aria-hidden="true" />
                      </button>
                    </div>
                  </div>
                  <div className="grid grid-cols-2 gap-2">
                    <div>
                      <label htmlFor="rev-amt" className="block text-xs font-semibold text-zinc-700">
                        Doanh thu (VNĐ)
                      </label>
                      <input
                        id="rev-amt"
                        type="number"
                        min={0}
                        required
                        value={formRevenue}
                        onChange={(e) => setFormRevenue(e.target.value)}
                        className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50 px-3 py-2 text-sm"
                      />
                    </div>
                    <div>
                      <label htmlFor="rev-orders" className="block text-xs font-semibold text-zinc-700">
                        Số đơn hàng
                      </label>
                      <input
                        id="rev-orders"
                        type="number"
                        min={0}
                        required
                        value={formOrders}
                        onChange={(e) => setFormOrders(e.target.value)}
                        className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50 px-3 py-2 text-sm"
                      />
                    </div>
                  </div>
                  <div>
                    <label htmlFor="rev-note" className="block text-xs font-semibold text-zinc-700">
                      Ghi chú
                    </label>
                    <input
                      id="rev-note"
                      type="text"
                      value={formNote}
                      onChange={(e) => setFormNote(e.target.value)}
                      placeholder="VD: Đã đối soát POS + chuyển khoản"
                      className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50 px-3 py-2 text-sm"
                    />
                  </div>
                  <button
                    type="submit"
                    disabled={submitting}
                    className="inline-flex w-full cursor-pointer items-center justify-center gap-2 rounded-xl bg-teal-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-teal-700 disabled:opacity-60"
                  >
                    <TrendingUp className="h-4 w-4" aria-hidden="true" />
                    {submitting ? 'Đang lưu...' : 'Lưu doanh thu ngày'}
                  </button>
                </form>
              </Card>
            )}

            <Card className={`p-5 ${canInputRevenue ? 'lg:col-span-8' : 'lg:col-span-12'}`}>
              <h2 className="font-display text-base font-bold text-zinc-950">
                Sổ doanh thu theo ngày ({summary.revenues.length})
              </h2>
              <div className="mt-4 overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead>
                    <tr className="border-b border-zinc-200 text-zinc-500">
                      <th className="py-2 pr-3">Ngày &amp; Chi nhánh</th>
                      <th className="py-2 pr-3">Doanh thu</th>
                      <th className="py-2 pr-3">Trạng thái</th>
                      <th className="py-2 text-right">Thao tác</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-zinc-100">
                    {summary.revenues.length === 0 ? (
                      <tr>
                        <td colSpan={4} className="py-6 text-center text-zinc-500">
                          Chưa có dữ liệu doanh thu trong khoảng ngày đã chọn.
                        </td>
                      </tr>
                    ) : (
                      summary.revenues.map((r) => {
                        const locked = r.status === 'LOCKED';
                        return (
                          <tr key={r.id}>
                            <td className="py-2.5 pr-3">
                              <p className="font-semibold text-zinc-900">
                                {r.revenueDate} · {r.branchName}
                              </p>
                              <p className="text-[11px] text-zinc-500">
                                {r.orderCount} đơn · {r.recordedByName}
                              </p>
                            </td>
                            <td className="py-2.5 pr-3 font-bold text-teal-700">
                              {formatVnd(r.totalRevenue)}
                            </td>
                            <td className="py-2.5 pr-3">
                              <StatusBadge
                                label={formatRevenueStatusLabel(r.status)}
                                tone={locked ? 'success' : r.daysOpen >= 3 ? 'danger' : 'warning'}
                              />
                            </td>
                            <td className="py-2.5 text-right">
                              <div className="inline-flex items-center gap-1.5">
                                {canInputRevenue &&
                                  (!locked ? (
                                    <button
                                      type="button"
                                      onClick={() => handleLock(r)}
                                      className="inline-flex cursor-pointer items-center gap-1 rounded-lg bg-teal-600 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-teal-700"
                                    >
                                      <Lock className="h-3 w-3" aria-hidden="true" />
                                      Chốt khóa
                                    </button>
                                  ) : (
                                    <button
                                      type="button"
                                      onClick={() => {
                                        setEditTarget(r);
                                        setProposedRevenue(String(r.totalRevenue));
                                        setProposedOrders(String(r.orderCount));
                                        setEditReason('');
                                      }}
                                      className="cursor-pointer rounded-lg border border-amber-300 bg-amber-50 px-2.5 py-1 text-[11px] font-semibold text-amber-900 hover:bg-amber-100"
                                    >
                                      Xin sửa
                                    </button>
                                  ))}
                                <button
                                  type="button"
                                  onClick={() => handleViewHistory(r)}
                                  className="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-zinc-200 px-2 py-1 text-[11px] font-medium text-zinc-700 hover:bg-zinc-50"
                                >
                                  <History className="h-3 w-3" aria-hidden="true" />
                                  Lịch sử
                                </button>
                              </div>
                            </td>
                          </tr>
                        );
                      })
                    )}
                  </tbody>
                </table>
              </div>
            </Card>
          </div>

          {/* Request Edit Modal Inline Card (ACCOUNTANT only) */}
          {canInputRevenue && editTarget && (
            <Card className="border-amber-300 bg-amber-50/40 p-5">
              <h3 className="font-display text-sm font-bold text-amber-950">
                Yêu cầu sửa doanh thu đã khóa · {editTarget.branchName} ({editTarget.revenueDate})
              </h3>
              <form onSubmit={handleSubmitEditRequest} className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-4">
                <input
                  type="number"
                  min={0}
                  required
                  value={proposedRevenue}
                  onChange={(e) => setProposedRevenue(e.target.value)}
                  placeholder="Doanh thu đề xuất"
                  className="rounded-xl border border-zinc-200 bg-white px-3 py-2 text-sm"
                />
                <input
                  type="number"
                  min={0}
                  required
                  value={proposedOrders}
                  onChange={(e) => setProposedOrders(e.target.value)}
                  placeholder="Số đơn mới"
                  className="rounded-xl border border-zinc-200 bg-white px-3 py-2 text-sm"
                />
                <input
                  type="text"
                  required
                  value={editReason}
                  onChange={(e) => setEditReason(e.target.value)}
                  placeholder="Lý do điều chỉnh (BẮT BUỘC)"
                  className="rounded-xl border border-zinc-200 bg-white px-3 py-2 text-sm sm:col-span-2"
                />
                <div className="flex gap-2 sm:col-span-4">
                  <button
                    type="submit"
                    className="cursor-pointer rounded-xl bg-teal-600 px-4 py-2 text-xs font-semibold text-white hover:bg-teal-700"
                  >
                    Gửi Chủ hệ thống duyệt
                  </button>
                  <button
                    type="button"
                    onClick={() => setEditTarget(null)}
                    className="cursor-pointer rounded-xl border border-zinc-200 bg-white px-4 py-2 text-xs font-semibold text-zinc-700"
                  >
                    Hủy
                  </button>
                </div>
              </form>
            </Card>
          )}

          {/* Immutable Change History Drawer */}
          {historyTarget && (
            <Card className="p-5">
              <div className="flex items-center justify-between">
                <h3 className="font-display text-sm font-bold text-zinc-950">
                  Lịch sử bất biến · {historyTarget.branchName} ({historyTarget.revenueDate})
                </h3>
                <button
                  type="button"
                  onClick={() => setHistoryTarget(null)}
                  className="cursor-pointer text-xs font-semibold text-zinc-500 hover:text-zinc-900"
                >
                  Đóng
                </button>
              </div>
              <div className="mt-3 space-y-2 text-xs">
                {historyRows.map((h) => (
                  <div
                    key={h.id}
                    className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-zinc-200 bg-zinc-50 px-3 py-2"
                  >
                    <div>
                      <span className="font-semibold text-zinc-900">
                        {formatRevenueActionLabel(h.action)}
                      </span>
                      <span className="ml-2 text-zinc-600">
                        {h.oldValue !== null ? formatVnd(h.oldValue) : '—'} →{' '}
                        {h.newValue !== null ? formatVnd(h.newValue) : '—'}
                      </span>
                      {h.reason && <p className="text-[11px] text-zinc-500">Lý do: {h.reason}</p>}
                    </div>
                    <div className="text-right text-[11px] text-zinc-500">
                      <p>{h.actorName}</p>
                      {h.approvedByName && <p>Duyệt: {h.approvedByName}</p>}
                    </div>
                  </div>
                ))}
              </div>
            </Card>
          )}

          {/* Edit Requests Approval + Manual Time Adjustment Cross-Check */}
          <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
            <Card className="p-5">
              <div className="flex items-center gap-2">
                <CheckCircle2 className="h-4 w-4 text-teal-600" aria-hidden="true" />
                <h2 className="font-display text-base font-bold text-zinc-950">
                  Yêu cầu sửa doanh thu đã khóa ({editRequests.length})
                </h2>
              </div>
              <div className="mt-3 space-y-3">
                {editRequests.length === 0 ? (
                  <p className="text-xs text-zinc-500">Không có yêu cầu điều chỉnh doanh thu nào.</p>
                ) : (
                  editRequests.map((req) => (
                    <div key={req.id} className="rounded-xl border border-zinc-200 p-3 text-xs">
                      <div className="flex items-center justify-between">
                        <p className="font-semibold text-zinc-900">
                          {req.branchName} · {req.revenueDate}
                        </p>
                        <StatusBadge
                          label={formatEditRequestStatusLabel(req.status)}
                          tone={
                            req.status === 'APPROVED'
                              ? 'success'
                              : req.status === 'REJECTED'
                                ? 'danger'
                                : 'warning'
                          }
                        />
                      </div>
                      <p className="mt-1 text-zinc-700">
                        {formatVnd(req.currentRevenue)} →{' '}
                        <span className="font-bold text-teal-700">
                          {formatVnd(req.proposedRevenue)}
                        </span>
                      </p>
                      <p className="mt-1 text-zinc-600">Lý do: {req.reason}</p>
                      {canApproveLocked && req.status === 'PENDING' && (
                        <div className="mt-2 flex gap-2">
                          <button
                            type="button"
                            onClick={() => handleDecideEditRequest(req, 'APPROVE')}
                            className="cursor-pointer rounded-lg bg-teal-600 px-3 py-1 text-xs font-semibold text-white hover:bg-teal-700"
                          >
                            Phê duyệt
                          </button>
                          <button
                            type="button"
                            onClick={() => handleDecideEditRequest(req, 'REJECT')}
                            className="cursor-pointer rounded-lg border border-red-200 bg-red-50 px-3 py-1 text-xs font-semibold text-red-700 hover:bg-red-100"
                          >
                            Từ chối
                          </button>
                        </div>
                      )}
                    </div>
                  ))
                )}
              </div>
            </Card>

            <Card className="p-5">
              <div className="flex items-center gap-2">
                <ClipboardCheck className="h-4 w-4 text-teal-600" aria-hidden="true" />
                <h2 className="font-display text-base font-bold text-zinc-950">
                  Đối soát điều chỉnh giờ công thủ công ({manualAdjustments.length})
                </h2>
              </div>
              <div className="mt-3 space-y-2.5">
                {manualAdjustments.length === 0 ? (
                  <p className="text-xs text-zinc-500">
                    Chưa có lượt chỉnh sửa giờ chấm công thủ công nào được duyệt.
                  </p>
                ) : (
                  manualAdjustments.map((m) => (
                    <div key={m.requestId} className="rounded-xl border border-zinc-200 bg-zinc-50 p-3 text-xs">
                      <p className="font-semibold text-zinc-900">
                        {m.employeeDisplay} · {m.branchName}
                      </p>
                      <p className="mt-0.5 text-zinc-600">Nội dung: {m.summary}</p>
                      <p className="mt-0.5 text-zinc-600">
                        Người duyệt: <span className="font-semibold">{m.approverName}</span> — Lý do:{' '}
                        {m.approverComment}
                      </p>
                    </div>
                  ))
                )}
              </div>
            </Card>
          </div>
        </>
      ) : null}
    </div>
  );
}
