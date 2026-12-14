'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { Calculator, Download, Lock, Wallet } from 'lucide-react';
import { BranchDto, OrgType, PayslipDetailDto, PayrollRunData, webAdminApi } from '../../shared/api/client';
import { Card, StateNotice, StatusBadge } from '../../shared/ui/Primitives';

interface PayrollPanelProps {
  token: string;
  userRole: string;
  orgType?: OrgType;
  branches?: BranchDto[];
  selectedBranchId?: string;
}

export function PayrollPanel({
  token,
  userRole,
  orgType = 'HYBRID',
  branches = [],
  selectedBranchId = 'ALL',
}: PayrollPanelProps) {
  const activeBranch = branches.find((b) => b.id === selectedBranchId) || (branches.length === 1 ? branches[0] : null);
  const effectiveCafe = activeBranch ? activeBranch.branchType === 'CAFE' : orgType === 'CAFE';
  const [slips, setSlips] = useState<PayslipDetailDto[]>([]);
  const [selectedMode, setSelectedMode] = useState<'MONTHLY_FIXED' | 'HOURLY_SHIFT'>(
    effectiveCafe ? 'HOURLY_SHIFT' : 'MONTHLY_FIXED'
  );
  const [roundingRule, setRoundingRule] = useState<'ACTUAL_MINUTES' | 'ROUND_15_MIN' | 'PER_SHIFT_FLAT'>(
    'ACTUAL_MINUTES'
  );
  const mode = selectedMode;
  const [loading, setLoading] = useState(true);
  const [running, setRunning] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [runResult, setRunResult] = useState<PayrollRunData | null>(null);
  const [exportNotice, setExportNotice] = useState<string | null>(null);

  const [moduleUnavailable, setModuleUnavailable] = useState(false);

  const canRunPayroll = ['MANAGER', 'OWNER', 'ADMIN', 'HR', 'ACCOUNTANT'].includes(userRole.toUpperCase());

  const loadPayslips = useCallback(
    async (signal?: AbortSignal) => {
      setLoading(true);
      setError(null);
      setModuleUnavailable(false);
      try {
        const data = await webAdminApi.getPayslipDetails(token, signal);
        setSlips(data);
      } catch (err) {
        if ((err as Error).name !== 'AbortError') {
          const msg = err instanceof Error ? err.message : 'Không thể tải dữ liệu phiếu lương.';
          if (msg.includes('chưa sẵn sàng')) {
            setModuleUnavailable(true);
            setSlips([]);
          } else {
            setError(msg);
          }
        }
      } finally {
        setLoading(false);
      }
    },
    [token]
  );

  useEffect(() => {
    const controller = new AbortController();
    loadPayslips(controller.signal);
    return () => controller.abort();
  }, [loadPayslips]);

  const activeSlip = slips.find((s) => s.mode === mode) || slips[0] || null;

  const handleLockPayroll = async () => {
    setRunning(true);
    setError(null);
    setExportNotice(null);
    try {
      const res = await webAdminApi.runPayroll(token, {
        periodStart: '2026-12-01',
        periodEnd: '2026-12-31',
      });
      setRunResult(res);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể chốt kỳ lương lúc này.');
    } finally {
      setRunning(false);
    }
  };

  const handleExportCsv = () => {
    if (!activeSlip) return;
    const rows = [
      ['Khoản mục', 'Số tiền'],
      ...activeSlip.items.map((i) => [i.label, i.amountLabel]),
      ['Thực lĩnh', activeSlip.netAmountLabel],
    ];
    const csv = '\uFEFF' + rows.map((r) => r.map((c) => `"${c.replace(/"/g, '""')}"`).join(',')).join('\n');
    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `bang-luong-${mode === 'MONTHLY_FIXED' ? 'office' : 'cafe'}-12-2026.csv`;
    a.click();
    URL.revokeObjectURL(url);
    setExportNotice('Đã xuất tệp CSV bảng lương kỳ 12/2026.');
  };

  return (
    <div className="space-y-6">
      {runResult && (
        <StateNotice
          kind="success"
          message={`Đã chốt và khóa sổ bảng lương kỳ ${runResult.periodStart} – ${runResult.periodEnd} (${runResult.payslipCount} phiếu lương).`}
        />
      )}
      {exportNotice && <StateNotice kind="success" message={exportNotice} />}
      {error && <StateNotice kind="error" message={error} onRetry={() => loadPayslips()} />}

      <Card
        title="Bảng công & Chốt lương 2 chế độ (Tách độc lập theo Hợp đồng)"
        subtitle={`Phạm vi: ${activeBranch ? activeBranch.name : `Toàn tổ chức (${branches.length || 2} chi nhánh)`} · Hỗ trợ song song Full-time (lương tháng) và Part-time (lương giờ/ca) theo BLLĐ 2019`}
        action={
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={handleExportCsv}
              disabled={!activeSlip}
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
        {/* Independent Contract PayPolicy Switch + Hourly Rounding Selector */}
        <div className="mb-6 flex flex-wrap items-center justify-between gap-3">
          <div className="inline-flex rounded-xl bg-zinc-100 p-1">
            <button
              type="button"
              onClick={() => setSelectedMode('MONTHLY_FIXED')}
              className={`cursor-pointer rounded-lg px-4 py-2 text-xs font-semibold transition-colors ${
                mode === 'MONTHLY_FIXED'
                  ? 'bg-white text-zinc-950 shadow-sm'
                  : 'text-zinc-600 hover:text-zinc-900'
              }`}
            >
              Lương tháng cố định (Full-time)
            </button>
            <button
              type="button"
              onClick={() => setSelectedMode('HOURLY_SHIFT')}
              className={`cursor-pointer rounded-lg px-4 py-2 text-xs font-semibold transition-colors ${
                mode === 'HOURLY_SHIFT'
                  ? 'bg-white text-zinc-950 shadow-sm'
                  : 'text-zinc-600 hover:text-zinc-900'
              }`}
            >
              Lương giờ / theo ca (Part-time)
            </button>
          </div>

          <div className="flex items-center gap-2">
            <label htmlFor="rounding-rule" className="text-xs font-semibold text-zinc-500">
              Quy đổi công:
            </label>
            <select
              id="rounding-rule"
              value={roundingRule}
              onChange={(e) =>
                setRoundingRule(
                  e.target.value as 'ACTUAL_MINUTES' | 'ROUND_15_MIN' | 'PER_SHIFT_FLAT'
                )
              }
              className="rounded-xl border border-zinc-200 bg-zinc-50 px-3 py-1.5 text-xs font-semibold text-zinc-800"
            >
              <option value="ACTUAL_MINUTES">Theo phút thực tế (Check-in/out)</option>
              <option value="ROUND_15_MIN">Làm tròn đối xứng 15 phút</option>
              <option value="PER_SHIFT_FLAT">Khoán trọn gói theo ca</option>
            </select>
          </div>
        </div>

        {loading ? (
          <StateNotice kind="loading" message="Đang tổng hợp bảng công và phiếu lương..." />
        ) : moduleUnavailable ? (
          <StateNotice
            kind="empty"
            message="Phân hệ Bảng công & Tính lương hiện đang chờ tích hợp dịch vụ tính lương. Bạn có thể tiếp tục sử dụng đầy đủ các mục Hiện diện, Xếp ca, Phê duyệt, Nhân sự và Chi nhánh."
          />
        ) : !activeSlip ? (
          <StateNotice kind="empty" message="Chưa có phiếu lương nào trong kỳ này." />
        ) : (
          <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
            {/* Solid Teal Hero Summary Card */}
            <div className="flex flex-col justify-between rounded-2xl bg-teal-600 p-6 text-white lg:col-span-5">
              <div>
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold uppercase tracking-wide text-teal-100">
                    Thực lĩnh {activeSlip.periodLabel}
                  </span>
                  <Wallet className="h-5 w-5 text-teal-200" aria-hidden="true" />
                </div>
                <p className="mt-4 font-display text-3xl font-bold tracking-tight tabular-nums sm:text-4xl">
                  {activeSlip.netAmountLabel}
                </p>
                <p className="mt-2 text-sm text-teal-50">{activeSlip.summaryLine}</p>
              </div>
              <div className="mt-6 flex items-center justify-between border-t border-teal-500/50 pt-4 text-xs text-teal-100">
                <span className="inline-flex items-center gap-1.5">
                  <Calculator className="h-4 w-4" aria-hidden="true" />
                  Đêm +30% · OT 150% · Nghỉ tuần 200% · Lễ 300%
                </span>
                <StatusBadge label={runResult ? 'Đã khóa sổ' : 'Sẵn sàng chốt'} tone="success" />
              </div>
            </div>

            {/* Itemized Breakdown Table */}
            <div className="rounded-2xl border border-zinc-200 bg-white p-5 lg:col-span-7">
              <h3 className="text-sm font-semibold text-zinc-950">Chi tiết thu nhập &amp; khấu trừ</h3>
              <div className="mt-4 divide-y divide-zinc-100">
                {activeSlip.items.map((item) => {
                  const toneClass =
                    item.tone === 'POSITIVE'
                      ? 'text-emerald-600'
                      : item.tone === 'NEGATIVE'
                        ? 'text-red-600'
                        : 'text-zinc-950';
                  return (
                    <div key={item.label} className="flex items-center justify-between gap-4 py-3 text-sm">
                      <span className="text-zinc-600">{item.label}</span>
                      <span className={`font-semibold tabular-nums ${toneClass}`}>{item.amountLabel}</span>
                    </div>
                  );
                })}
              </div>
            </div>
          </div>
        )}
      </Card>
    </div>
  );
}
