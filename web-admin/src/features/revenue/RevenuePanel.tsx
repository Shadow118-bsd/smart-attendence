'use client';

import React, { useCallback, useEffect, useState } from 'react';
import {
  AlertTriangle,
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

function isoDateOffset(daysOffset: number): string {
  const d = new Date();
  d.setDate(d.getDate() + daysOffset);
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function RevenuePanel({ token, userRole, branches, selectedBranchId }: RevenuePanelProps) {
  const upperRole = userRole.toUpperCase();
  const canApproveLocked = upperRole === 'OWNER' || upperRole === 'ADMIN';

  const [fromDate, setFromDate] = useState(isoDateOffset(-29));
  const [toDate, setToDate] = useState(isoDateOffset(0));
  const [summary, setSummary] = useState<RevenueSummaryDto | null>(null);
  const [editRequests, setEditRequests] = useState<RevenueEditRequestDto[]>([]);
  const [manualAdjustments, setManualAdjustments] = useState<ManualAdjustmentAuditDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  // Upsert form
  const [formBranchId, setFormBranchId] = useState(
    selectedBranchId !== 'ALL' ? selectedBranchId : branches[0]?.id || ''
  );
  const [formDate, setFormDate] = useState(isoDateOffset(0));
  const [formRevenue, setFormRevenue] = useState('12500000');
  const [formOrders, setFormOrders] = useState('185');
  const [formNote, setFormNote] = useState('');
  const [submitting, setSubmitting] = useState(false);

  // Request edit modal state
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

  const loadData = useCallback(
    async (signal?: AbortSignal) => {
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

  const handleSaveRevenue = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!formBranchId) return;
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
    if (!editTarget) return;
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
        decisionNote: decision === 'APPROVE' ? 'Chủ hệ thống đã đối soát và phê duyệt' : 'Từ chối điều chỉnh',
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

      {/* Date Range & Overdue Check Toolbar */}
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-zinc-200 bg-white p-4">
        <div className="flex flex-wrap items-center gap-3">
          <div>
            <label htmlFor="rev-from" className="block text-[11px] font-semibold text-zinc-500">
              Từ ngày
            </label>
            <input
              id="rev-from"
              type="date"
              value={fromDate}
              onChange={(e) => setFromDate(e.target.value)}
              className="mt-0.5 rounded-lg border border-zinc-200 px-2.5 py-1.5 text-xs font-medium text-zinc-900"
            />
          </div>
          <div>
            <label htmlFor="rev-to" className="block text-[11px] font-semibold text-zinc-500">
              Đến ngày
            </label>
            <input
              id="rev-to"
              type="date"
              value={toDate}
              onChange={(e) => setToDate(e.target.value)}
              className="mt-0.5 rounded-lg border border-zinc-200 px-2.5 py-1.5 text-xs font-medium text-zinc-900"
            />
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

      {/* Top KPI Cards */}
      {loading && !summary ? (
        <StateNotice kind="loading" message="Đang tải báo cáo doanh thu & Labor Cost..." />
      ) : summary ? (
        <>
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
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

          {/* Branch Breakdown & Staff ("Họ tên - Chức danh") */}
          <Card className="p-5">
            <div className="flex items-center gap-2">
              <Store className="h-4 w-4 text-teal-600" aria-hidden="true" />
              <h2 className="font-display text-base font-bold text-zinc-950">
                Chi tiết chi nhánh &amp; Nhân sự (Họ tên - Chức danh)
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
                        {b.address || 'Chưa cập nhật địa chỉ'} · Đóng cửa: {b.closingTime || '22:00'} ·
                        GPS {b.geofenceRadiusMeters}m · {b.approvedWifiCount} Wi-Fi
                      </p>
                    </div>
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
                  </div>
                  <div className="mt-3 grid grid-cols-3 gap-2 rounded-lg bg-white p-2.5 text-xs">
                    <div>
                      <p className="text-zinc-500">Doanh thu</p>
                      <p className="font-bold text-teal-700">{formatVnd(b.totalRevenue)}</p>
                    </div>
                    <div>
                      <p className="text-zinc-500">Quỹ lương</p>
                      <p className="font-bold text-zinc-900">{formatVnd(b.payrollCost)}</p>
                    </div>
                    <div>
                      <p className="text-zinc-500">Nhân sự</p>
                      <p className="font-bold text-zinc-900">{b.staffCount} người</p>
                    </div>
                  </div>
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
                </div>
              ))}
            </div>
          </Card>

          {/* Enter Daily Revenue + Daily Ledger */}
          <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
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
                  <input
                    id="rev-date"
                    type="date"
                    required
                    value={formDate}
                    onChange={(e) => setFormDate(e.target.value)}
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50 px-3 py-2 text-sm"
                  />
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

            <Card className="p-5 lg:col-span-8">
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
                                {!locked ? (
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
                                )}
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

          {/* Request Edit Modal Inline Card */}
          {editTarget && (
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
                          label={req.status}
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
