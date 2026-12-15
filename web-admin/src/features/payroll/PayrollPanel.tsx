'use client';

import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Calculator, CheckCircle2, Download, Lock, Plus, RefreshCw, Wallet } from 'lucide-react';
import {
  ActivePolicyAssignmentDto,
  BranchDto,
  ManagedUserDto,
  OrgType,
  PayrollPreviewDto,
  PayrollReportRowDto,
  PayrollRunData,
  webAdminApi,
} from '../../shared/api/client';
import { Card, StateNotice, StatusBadge } from '../../shared/ui/Primitives';

interface PayrollPanelProps {
  token: string;
  userRole: string;
  orgType?: OrgType;
  branches?: BranchDto[];
  selectedBranchId?: string;
}

function formatVnd(amount: number | null | undefined): string {
  if (amount === null || amount === undefined) return '—';
  return `${Math.round(amount).toLocaleString('vi-VN')} đ`;
}

function formatHours(minutes: number): string {
  return `${(minutes / 60).toFixed(1)}h`;
}

function formatIssueReason(reason: string): string {
  switch (reason) {
    case 'MISSING_MARK':
      return 'Thiếu mốc check-in hoặc check-out';
    case 'PENDING':
      return 'Đang có giải trình chờ duyệt';
    case 'POLICY_MISMATCH':
      return 'Chưa gán chính sách lương phù hợp kỳ này';
    case 'NO_WORK_IN_PERIOD':
      return 'Chưa có công phát sinh trong kỳ';
    case 'NO_STANDARD':
      return 'Chưa có lịch ca chuẩn trong kỳ';
    case 'VERIFY_SHORTFALL':
      return 'Thiếu giờ làm so với lịch ca';
    case 'VERIFY_EXTRA_TIME':
      return 'Có thời gian ngoài khung ca chưa duyệt tăng ca';
    case 'OVERLAP':
      return 'Có khung thời gian bị chồng lấn';
    default:
      return 'Cần kiểm tra lại dữ liệu chấm công';
  }
}

function resolveMonthBounds(ym: string): { from: string; to: string } {
  const [yStr, mStr] = ym.split('-');
  const year = Number(yStr) || 2026;
  const month = Number(mStr) || 12;
  const lastDay = new Date(Date.UTC(year, month, 0)).getUTCDate();
  const pad = (n: number) => String(n).padStart(2, '0');
  return {
    from: `${year}-${pad(month)}-01`,
    to: `${year}-${pad(month)}-${pad(lastDay)}`,
  };
}

function defaultMonthString(): string {
  const now = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}`;
}

export function PayrollPanel({
  token,
  userRole,
  orgType = 'HYBRID',
  branches = [],
  selectedBranchId = 'ALL',
}: PayrollPanelProps) {
  const activeBranch =
    branches.find((b) => b.id === selectedBranchId) || (branches.length === 1 ? branches[0] : null);
  const [periodMonth, setPeriodMonth] = useState<string>(defaultMonthString);
  const { from: periodStart, to: periodEnd } = useMemo(
    () => resolveMonthBounds(periodMonth),
    [periodMonth]
  );

  const [modeFilter, setModeFilter] = useState<'ALL' | 'MONTHLY_FIXED' | 'HOURLY_SHIFT'>('ALL');
  const [reports, setReports] = useState<PayrollReportRowDto[]>([]);
  const [users, setUsers] = useState<ManagedUserDto[]>([]);
  const [activePolicies, setActivePolicies] = useState<ActivePolicyAssignmentDto[]>([]);
  const [preview, setPreview] = useState<PayrollPreviewDto | null>(null);
  const [loading, setLoading] = useState(true);
  const [previewing, setPreviewing] = useState(false);
  const [running, setRunning] = useState(false);
  const [savingPolicy, setSavingPolicy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [runResult, setRunResult] = useState<PayrollRunData | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [moduleUnavailable, setModuleUnavailable] = useState(false);

  // Inline pay-policy assignment form (OWNER/ADMIN)
  const [showPolicyForm, setShowPolicyForm] = useState(false);
  const [policyName, setPolicyName] = useState('Chính sách lương cơ bản');
  const [policyEmpId, setPolicyEmpId] = useState('');
  const [policyMode, setPolicyMode] = useState<'MONTHLY_FIXED' | 'HOURLY_SHIFT'>('MONTHLY_FIXED');
  const [policyRounding, setPolicyRounding] = useState<'ACTUAL_MINUTES' | 'ROUND_15_MIN' | 'PER_SHIFT_FLAT'>(
    'ACTUAL_MINUTES'
  );
  const [policyBaseRate, setPolicyBaseRate] = useState('12000000');

  const upperRole = userRole.toUpperCase();
  const canRunPayroll = ['MANAGER', 'OWNER', 'ADMIN', 'HR', 'ACCOUNTANT'].includes(upperRole);
  const canManagePolicies = ['OWNER', 'ADMIN', 'ACCOUNTANT'].includes(upperRole);
  const canUpdatePayRate = ['OWNER', 'ADMIN', 'HR', 'ACCOUNTANT'].includes(upperRole);

  const loadReports = useCallback(
    async (signal?: AbortSignal) => {
      setLoading(true);
      setError(null);
      setModuleUnavailable(false);
      try {
        const [rows, userList, policyList] = await Promise.all([
          webAdminApi.getPayrollReports(token, periodStart, periodEnd, selectedBranchId, signal),
          webAdminApi.getUsers(token, signal).catch(() => [] as ManagedUserDto[]),
          webAdminApi.getActivePayPolicies(token, periodStart, periodEnd, signal).catch(() => [] as ActivePolicyAssignmentDto[]),
        ]);
        setReports(rows);
        setUsers(userList);
        setActivePolicies(policyList);
        if (!policyEmpId && userList.length > 0) {
          setPolicyEmpId(userList[0].id);
        }
      } catch (err) {
        if ((err as Error).name !== 'AbortError') {
          const msg = err instanceof Error ? err.message : 'Không thể tải báo cáo bảng lương.';
          if (msg.includes('chưa sẵn sàng') || msg.includes('Không thể kết nối')) {
            setModuleUnavailable(true);
            setReports([]);
          } else {
            setError(msg);
          }
        }
      } finally {
        setLoading(false);
      }
    },
    [token, periodStart, periodEnd, selectedBranchId, policyEmpId]
  );

  useEffect(() => {
    const controller = new AbortController();
    loadReports(controller.signal);
    return () => controller.abort();
  }, [loadReports]);

  const filteredReports = useMemo(
    () =>
      modeFilter === 'ALL'
        ? reports
        : reports.filter((r) => r.employmentType === modeFilter),
    [reports, modeFilter]
  );

  const totalNet = useMemo(
    () => filteredReports.reduce((acc, r) => acc + (r.netAmount ?? 0), 0),
    [filteredReports]
  );

  const totalRegularMinutes = useMemo(
    () => filteredReports.reduce((acc, r) => acc + r.regularMinutes, 0),
    [filteredReports]
  );

  const totalOtMinutes = useMemo(
    () => filteredReports.reduce((acc, r) => acc + r.otMinutes, 0),
    [filteredReports]
  );

  const handlePreview = async () => {
    setPreviewing(true);
    setError(null);
    setNotice(null);
    try {
      const res = await webAdminApi.previewPayrollRun(token, {
        periodStart,
        periodEnd,
        branchId: selectedBranchId,
      });
      setPreview(res);
      if (res.employees.length === 0) {
        setNotice('Chưa có nhân sự nào có lịch ca phát sinh cần chốt trong kỳ này.');
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể kiểm tra trước kỳ lương lúc này.');
    } finally {
      setPreviewing(false);
    }
  };

  const handleLockPayroll = async () => {
    setRunning(true);
    setError(null);
    setNotice(null);
    try {
      const res = await webAdminApi.runPayroll(token, {
        periodStart,
        periodEnd,
        branchId: selectedBranchId,
        previewVersion: preview?.previewVersion || null,
      });
      setRunResult(res);
      setPreview(null);
      await loadReports();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể chốt kỳ lương. Hãy bấm Kiểm tra trước để xem nhân sự còn thiếu điều kiện.');
    } finally {
      setRunning(false);
    }
  };

  const openPolicyForEmployee = (u: ManagedUserDto) => {
    setPolicyEmpId(u.id);
    const m = u.employmentType === 'HOURLY_SHIFT' ? 'HOURLY_SHIFT' : 'MONTHLY_FIXED';
    setPolicyMode(m);
    const rate =
      u.hourlyRate && u.hourlyRate > 0
        ? String(Math.round(u.hourlyRate))
        : m === 'HOURLY_SHIFT'
          ? '25000'
          : '12000000';
    setPolicyBaseRate(rate);
    setPolicyName(`${m === 'HOURLY_SHIFT' ? 'Lương giờ' : 'Lương tháng'} ${u.fullName} (${periodMonth})`);
    setShowPolicyForm(true);
  };

  const handleSavePolicy = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!policyEmpId) {
      setError('Vui lòng chọn nhân sự cần gán chính sách lương.');
      return;
    }
    const baseRateNum = Number(policyBaseRate);
    if (!Number.isFinite(baseRateNum) || baseRateNum <= 0) {
      setError('Mức lương cơ bản hoặc đơn giá giờ phải lớn hơn 0.');
      return;
    }
    setSavingPolicy(true);
    setError(null);
    setNotice(null);
    try {
      const existingPolicy = activePolicies.find(
        (p) => p.employeeId === policyEmpId && p.assignedCount <= 1
      );
      const policyId =
        existingPolicy?.policyId ||
        (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
          ? crypto.randomUUID()
          : '00000000-0000-4000-8000-000000000099');
      const nextVersion = existingPolicy ? existingPolicy.version : 0;
      if (canUpdatePayRate) {
        await webAdminApi
          .updateUserPayRate(token, policyEmpId, {
            employmentType: policyMode,
            hourlyRate: baseRateNum,
          })
          .catch(() => {});
      }
      await webAdminApi.upsertPayPolicy(token, policyId, {
        name: policyName.trim() || 'Chính sách lương',
        employmentType: policyMode,
        baseRate: baseRateNum,
        roundingRule: policyMode === 'MONTHLY_FIXED' ? 'ACTUAL_MINUTES' : policyRounding,
        effectiveFrom: periodStart,
        effectiveTo: periodEnd,
        employeeIds: [policyEmpId],
        version: nextVersion,
      });
      setNotice('Đã lưu mức lương và gán chính sách lương cho nhân sự thành công.');
      setShowPolicyForm(false);
      await loadReports();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể lưu chính sách lương lúc này.');
    } finally {
      setSavingPolicy(false);
    }
  };

  const handleExportCsv = () => {
    if (filteredReports.length === 0) return;
    const rows = [
      ['Mã NV', 'Họ tên', 'Chi nhánh', 'Chế độ', 'Giờ chuẩn', 'Giờ OT', 'Giờ đêm', 'Thực lĩnh', 'Trạng thái'],
      ...filteredReports.map((r) => [
        r.employeeCode || r.employeeId.slice(0, 8),
        r.employeeName,
        r.branchName || '—',
        r.employmentType === 'HOURLY_SHIFT' ? 'Lương giờ / theo ca' : 'Lương tháng cố định',
        formatHours(r.regularMinutes),
        formatHours(r.otMinutes),
        formatHours(r.nightMinutes),
        formatVnd(r.netAmount),
        r.status === 'LOCKED' ? 'Đã khóa sổ' : r.status === 'PAID' ? 'Đã thanh toán' : 'Đang đối soát',
      ]),
    ];
    const csv = '\uFEFF' + rows.map((r) => r.map((c) => `"${String(c).replace(/"/g, '""')}"`).join(',')).join('\n');
    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `bang-luong-${periodMonth}.csv`;
    a.click();
    URL.revokeObjectURL(url);
    setNotice(`Đã xuất tệp CSV bảng lương kỳ ${periodMonth}.`);
  };

  const userNameMap = useMemo(() => {
    const m = new Map<string, string>();
    for (const u of users) m.set(u.id, `${u.fullName} (${u.employeeCode})`);
    return m;
  }, [users]);

  return (
    <div className="space-y-6">
      {runResult && (
        <StateNotice
          kind="success"
          message={`Đã chốt và khóa sổ bảng lương kỳ ${runResult.periodStart} – ${runResult.periodEnd} (${runResult.payslipCount} phiếu lương).`}
        />
      )}
      {notice && <StateNotice kind="success" message={notice} />}
      {error && <StateNotice kind="error" message={error} onRetry={() => loadReports()} />}

      <Card
        title="Bảng công & Chốt lương 2 chế độ (Tách độc lập theo Hợp đồng)"
        subtitle={`Phạm vi: ${activeBranch ? activeBranch.name : `Toàn tổ chức (${branches.length || 2} chi nhánh)`} · Mô hình ${orgType === 'CAFE' ? 'Quán Cafe' : orgType === 'OFFICE' ? 'Văn phòng' : 'Kết hợp'} · Hỗ trợ song song lương tháng và lương giờ/ca`}
        action={
          <div className="flex flex-wrap items-center gap-2">
            {canManagePolicies && !moduleUnavailable && (
              <button
                type="button"
                onClick={() => setShowPolicyForm((v) => !v)}
                className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl border border-teal-200 bg-teal-50 px-3.5 py-2 text-xs font-semibold text-teal-800 hover:bg-teal-100"
              >
                <Plus className="h-3.5 w-3.5" aria-hidden="true" />
                Gán chính sách lương
              </button>
            )}
            <button
              type="button"
              onClick={handlePreview}
              disabled={previewing || moduleUnavailable}
              className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl border border-zinc-200 bg-white px-3.5 py-2 text-xs font-semibold text-zinc-700 hover:bg-zinc-50 disabled:opacity-50"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${previewing ? 'animate-spin' : ''}`} aria-hidden="true" />
              {previewing ? 'Đang kiểm tra...' : 'Kiểm tra trước'}
            </button>
            <button
              type="button"
              onClick={handleExportCsv}
              disabled={filteredReports.length === 0}
              className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl border border-zinc-200 bg-white px-3.5 py-2 text-xs font-semibold text-zinc-700 hover:bg-zinc-50 disabled:opacity-50"
            >
              <Download className="h-3.5 w-3.5" aria-hidden="true" />
              Xuất CSV
            </button>
            {canRunPayroll && (
              <button
                type="button"
                onClick={handleLockPayroll}
                disabled={running || moduleUnavailable}
                className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl bg-teal-600 px-4 py-2 text-xs font-semibold text-white hover:bg-teal-700 disabled:opacity-50"
              >
                <Lock className="h-3.5 w-3.5" aria-hidden="true" />
                {running ? 'Đang chốt lương...' : 'Chốt & Khóa kỳ lương'}
              </button>
            )}
          </div>
        }
      >
        {/* Period & Mode Filters */}
        <div className="mb-6 flex flex-wrap items-center justify-between gap-3">
          <div className="inline-flex rounded-xl bg-zinc-100 p-1">
            {(
              [
                ['ALL', 'Tất cả'],
                ['MONTHLY_FIXED', 'Lương tháng (Full-time)'],
                ['HOURLY_SHIFT', 'Lương giờ / ca (Part-time)'],
              ] as const
            ).map(([key, label]) => (
              <button
                key={key}
                type="button"
                onClick={() => setModeFilter(key)}
                className={`cursor-pointer rounded-lg px-3.5 py-2 text-xs font-semibold transition-colors ${
                  modeFilter === key
                    ? 'bg-white text-zinc-950 shadow-sm'
                    : 'text-zinc-600 hover:text-zinc-900'
                }`}
              >
                {label}
              </button>
            ))}
          </div>

          <div className="flex items-center gap-2">
            <label htmlFor="payroll-month" className="text-xs font-semibold text-zinc-500">
              Kỳ lương:
            </label>
            <input
              id="payroll-month"
              type="month"
              value={periodMonth}
              onChange={(e) => {
                if (e.target.value) setPeriodMonth(e.target.value);
              }}
              className="rounded-xl border border-zinc-200 bg-zinc-50 px-3 py-1.5 text-xs font-semibold text-zinc-800"
            />
          </div>
        </div>

        {/* Inline Policy Assignment Form */}
        {showPolicyForm && canManagePolicies && (
          <form
            onSubmit={handleSavePolicy}
            className="mb-6 grid grid-cols-1 gap-3 rounded-2xl border border-teal-200 bg-teal-50/40 p-4 sm:grid-cols-2 lg:grid-cols-5"
          >
            <div>
              <label className="mb-1 block text-xs font-semibold text-zinc-700">Nhân sự</label>
              <select
                value={policyEmpId}
                onChange={(e) => {
                  const id = e.target.value;
                  setPolicyEmpId(id);
                  const found = users.find((u) => u.id === id);
                  if (found) {
                    const m = found.employmentType === 'HOURLY_SHIFT' ? 'HOURLY_SHIFT' : 'MONTHLY_FIXED';
                    setPolicyMode(m);
                    setPolicyBaseRate(
                      found.hourlyRate && found.hourlyRate > 0
                        ? String(Math.round(found.hourlyRate))
                        : m === 'HOURLY_SHIFT'
                          ? '25000'
                          : '12000000'
                    );
                  }
                }}
                className="w-full rounded-xl border border-zinc-200 bg-white px-3 py-2 text-xs text-zinc-800"
              >
                {users.map((u) => (
                  <option key={u.id} value={u.id}>
                    {u.fullName} ({u.employeeCode})
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-zinc-700">Tên chính sách</label>
              <input
                type="text"
                value={policyName}
                onChange={(e) => setPolicyName(e.target.value)}
                className="w-full rounded-xl border border-zinc-200 bg-white px-3 py-2 text-xs text-zinc-800"
              />
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-zinc-700">Chế độ tính lương</label>
              <select
                value={policyMode}
                onChange={(e) => setPolicyMode(e.target.value as 'MONTHLY_FIXED' | 'HOURLY_SHIFT')}
                className="w-full rounded-xl border border-zinc-200 bg-white px-3 py-2 text-xs text-zinc-800"
              >
                <option value="MONTHLY_FIXED">Lương tháng cố định</option>
                <option value="HOURLY_SHIFT">Lương giờ / theo ca</option>
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-semibold text-zinc-700">
                {policyMode === 'MONTHLY_FIXED' ? 'Lương tháng (VNĐ)' : 'Đơn giá giờ / ca (VNĐ)'}
              </label>
              <input
                type="number"
                min={1000}
                step={1000}
                value={policyBaseRate}
                onChange={(e) => setPolicyBaseRate(e.target.value)}
                className="w-full rounded-xl border border-zinc-200 bg-white px-3 py-2 text-xs text-zinc-800"
              />
            </div>
            <div className="flex items-end gap-2">
              {policyMode === 'HOURLY_SHIFT' && (
                <select
                  value={policyRounding}
                  onChange={(e) =>
                    setPolicyRounding(
                      e.target.value as 'ACTUAL_MINUTES' | 'ROUND_15_MIN' | 'PER_SHIFT_FLAT'
                    )
                  }
                  className="w-full rounded-xl border border-zinc-200 bg-white px-2 py-2 text-xs text-zinc-800"
                >
                  <option value="ACTUAL_MINUTES">Phút thực tế</option>
                  <option value="ROUND_15_MIN">Làm tròn 15p</option>
                  <option value="PER_SHIFT_FLAT">Khoán ca</option>
                </select>
              )}
              <button
                type="submit"
                disabled={savingPolicy}
                className="inline-flex shrink-0 cursor-pointer items-center gap-1 rounded-xl bg-teal-600 px-3.5 py-2 text-xs font-semibold text-white hover:bg-teal-700 disabled:opacity-50"
              >
                <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
                {savingPolicy ? 'Đang lưu...' : 'Lưu'}
              </button>
            </div>
          </form>
        )}

        {/* Preview Summary Banner */}
        {preview && preview.employees.length > 0 && (
          <div className="mb-6 rounded-2xl border border-zinc-200 bg-zinc-50 p-4">
            <h3 className="text-xs font-bold uppercase tracking-wide text-zinc-600">
              Kết quả kiểm tra trước kỳ {periodStart} – {periodEnd} ({preview.employees.length} nhân sự)
            </h3>
            <div className="mt-3 divide-y divide-zinc-200">
              {preview.employees.map((emp) => (
                <div key={`${emp.employeeId}-${emp.due}`} className="flex flex-wrap items-center justify-between gap-2 py-2 text-xs">
                  <span className="font-semibold text-zinc-800">
                    {userNameMap.get(emp.employeeId) || emp.employeeId.slice(0, 8)} · Kỳ đến {emp.due}
                  </span>
                  {emp.issues.length === 0 ? (
                    <StatusBadge label="Đủ điều kiện chốt" tone="success" />
                  ) : (
                    <span className="text-amber-700">
                      {emp.issues.map((i) => formatIssueReason(i.reason)).join(' · ')}
                    </span>
                  )}
                </div>
              ))}
            </div>
          </div>
        )}

        {loading ? (
          <StateNotice kind="loading" message="Đang tổng hợp bảng công và phiếu lương..." />
        ) : moduleUnavailable ? (
          <StateNotice
            kind="empty"
            message="Phân hệ Bảng công & Tính lương hiện chưa được kích hoạt trên máy chủ. Bạn có thể tiếp tục sử dụng đầy đủ các mục Hiện diện, Xếp ca, Phê duyệt, Nhân sự và Chi nhánh."
          />
        ) : filteredReports.length === 0 ? (
          <StateNotice
            kind="empty"
            message={`Chưa có phiếu lương nào đã khóa trong kỳ ${periodStart} – ${periodEnd}. Bấm "Kiểm tra trước" hoặc "Chốt & Khóa kỳ lương" sau khi gán chính sách lương và hoàn tất chấm công.`}
          />
        ) : (
          <div className="space-y-6">
            {/* Summary Banner */}
            <div className="grid grid-cols-1 gap-4 rounded-2xl bg-teal-600 p-6 text-white sm:grid-cols-3">
              <div>
                <div className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wide text-teal-100">
                  <Wallet className="h-4 w-4" aria-hidden="true" />
                  Tổng thực lĩnh kỳ {periodMonth}
                </div>
                <p className="mt-2 font-display text-2xl font-bold tabular-nums sm:text-3xl">
                  {formatVnd(totalNet)}
                </p>
              </div>
              <div>
                <span className="text-xs font-semibold uppercase tracking-wide text-teal-100">
                  Tổng giờ chuẩn / OT
                </span>
                <p className="mt-2 text-xl font-bold tabular-nums">
                  {formatHours(totalRegularMinutes)} · OT {formatHours(totalOtMinutes)}
                </p>
              </div>
              <div className="flex flex-col justify-between">
                <span className="inline-flex items-center gap-1.5 text-xs text-teal-100">
                  <Calculator className="h-4 w-4" aria-hidden="true" />
                  Đêm +30% · OT 150% · Nghỉ tuần 200% · Lễ 300%
                </span>
                <div className="mt-2">
                  <StatusBadge label={`${filteredReports.length} phiếu đã khóa sổ`} tone="success" />
                </div>
              </div>
            </div>

            {/* Payroll Report Table */}
            <div className="overflow-x-auto rounded-2xl border border-zinc-200 bg-white">
              <table className="min-w-full divide-y divide-zinc-200 text-left text-xs">
                <thead className="bg-zinc-50 font-semibold text-zinc-600">
                  <tr>
                    <th className="px-4 py-3">Nhân sự</th>
                    <th className="px-4 py-3">Chi nhánh</th>
                    <th className="px-4 py-3">Chế độ</th>
                    <th className="px-4 py-3 text-right">Giờ chuẩn</th>
                    <th className="px-4 py-3 text-right">OT / Đêm</th>
                    <th className="px-4 py-3 text-right">Thực lĩnh</th>
                    <th className="px-4 py-3">Trạng thái</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-zinc-100">
                  {filteredReports.map((r) => (
                    <tr key={`${r.payslipId}-${r.employeeId}`} className="hover:bg-zinc-50/70">
                      <td className="px-4 py-3">
                        <div className="font-semibold text-zinc-900">{r.employeeName}</div>
                        <div className="text-[11px] text-zinc-500">{r.employeeCode || r.periodLabel}</div>
                      </td>
                      <td className="px-4 py-3 text-zinc-700">{r.branchName || '—'}</td>
                      <td className="px-4 py-3 text-zinc-700">
                        {r.employmentType === 'HOURLY_SHIFT' ? 'Lương giờ / ca' : 'Lương tháng'}
                      </td>
                      <td className="px-4 py-3 text-right tabular-nums text-zinc-800">
                        {formatHours(r.regularMinutes)}
                      </td>
                      <td className="px-4 py-3 text-right tabular-nums text-zinc-600">
                        {formatHours(r.otMinutes)} / {formatHours(r.nightMinutes)}
                      </td>
                      <td className="px-4 py-3 text-right font-semibold tabular-nums text-teal-700">
                        {r.partialSlice ? 'Tách theo chi nhánh' : formatVnd(r.netAmount)}
                      </td>
                      <td className="px-4 py-3">
                        <StatusBadge
                          label={r.status === 'LOCKED' ? 'Đã khóa sổ' : r.status === 'PAID' ? 'Đã chi trả' : 'Tạm tính'}
                          tone={r.status === 'LOCKED' || r.status === 'PAID' ? 'success' : 'neutral'}
                        />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {/* Employee Payroll Roster for Accountant / Owner / Admin */}
        {!loading && !moduleUnavailable && users.length > 0 && (
          <div className="mt-6">
            <h3 className="mb-3 font-display text-sm font-bold text-zinc-900">
              Danh sách nhân sự làm lương kỳ {periodMonth}
            </h3>
            <div className="overflow-x-auto rounded-2xl border border-zinc-200 bg-white">
              <table className="min-w-full divide-y divide-zinc-200 text-left text-xs">
                <thead className="bg-zinc-50 font-semibold text-zinc-600">
                  <tr>
                    <th className="px-4 py-2.5">Nhân sự</th>
                    <th className="px-4 py-2.5">Chi nhánh</th>
                    <th className="px-4 py-2.5">Chế độ</th>
                    <th className="px-4 py-2.5 text-right">Mức lương hiện tại</th>
                    <th className="px-4 py-2.5">Trạng thái kỳ</th>
                    {canManagePolicies && <th className="px-4 py-2.5 text-right">Thao tác</th>}
                  </tr>
                </thead>
                <tbody className="divide-y divide-zinc-100">
                  {users
                    .filter((u) => u.active && u.role.toUpperCase() !== 'OWNER')
                    .filter((u) => selectedBranchId === 'ALL' || u.defaultBranchId === selectedBranchId)
                    .filter((u) => modeFilter === 'ALL' || u.employmentType === modeFilter)
                    .map((u) => {
                      const slip = reports.find((r) => r.employeeId === u.id);
                      const hasPolicy = activePolicies.some((p) => p.employeeId === u.id);
                      return (
                        <tr key={u.id} className="hover:bg-zinc-50/70">
                          <td className="px-4 py-2.5">
                            <p className="font-semibold text-zinc-900">
                              {u.displayNameWithTitle || u.fullName}
                            </p>
                            <p className="text-[11px] text-zinc-500">{u.employeeCode}</p>
                          </td>
                          <td className="px-4 py-2.5 text-zinc-700">{u.defaultBranchName || '—'}</td>
                          <td className="px-4 py-2.5 text-zinc-700">
                            {u.employmentType === 'HOURLY_SHIFT' ? 'Lương giờ / ca' : 'Lương tháng'}
                          </td>
                          <td className="px-4 py-2.5 text-right font-semibold tabular-nums text-zinc-900">
                            {u.hourlyRate && u.hourlyRate > 0
                              ? `${formatVnd(u.hourlyRate)}${u.employmentType === 'HOURLY_SHIFT' ? '/h' : '/tháng'}`
                              : 'Chưa thiết lập'}
                          </td>
                          <td className="px-4 py-2.5">
                            <StatusBadge
                              label={
                                slip
                                  ? `Đã khóa (${formatVnd(slip.netAmount)})`
                                  : hasPolicy
                                    ? 'Đã cài lương'
                                    : 'Chưa cài lương'
                              }
                              tone={slip ? 'success' : hasPolicy ? 'success' : 'warning'}
                            />
                          </td>
                          {canManagePolicies && (
                            <td className="px-4 py-2.5 text-right">
                              <button
                                type="button"
                                onClick={() => openPolicyForEmployee(u)}
                                className="cursor-pointer rounded-lg border border-teal-200 bg-teal-50 px-2.5 py-1 text-[11px] font-semibold text-teal-800 hover:bg-teal-100"
                              >
                                {hasPolicy ? 'Sửa mức lương' : 'Cài mức lương'}
                              </button>
                            </td>
                          )}
                        </tr>
                      );
                    })}
                </tbody>
              </table>
            </div>
          </div>
        )}
      </Card>
    </div>
  );
}
