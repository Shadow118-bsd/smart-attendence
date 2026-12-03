'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { CalendarDays, Clock, Moon, Plus, RefreshCw, Sparkles } from 'lucide-react';
import { BranchDto, OrgType, WorkShiftDto, webAdminApi } from '../../shared/api/client';
import { Card, StateNotice, StatusBadge } from '../../shared/ui/Primitives';
import { formatBreakPolicyLabel, formatShiftPatternLabel } from '../../shared/utils/uxCopy';

interface RosterPanelProps {
  token: string;
  branches: BranchDto[];
  userRole?: string;
  orgType?: OrgType;
  selectedBranchId?: string;
}

const WEEK_DAYS = [
  { key: 'T2', label: 'T2 · 01/12' },
  { key: 'T3', label: 'T3 · 02/12' },
  { key: 'T4', label: 'T4 · 03/12' },
  { key: 'T5', label: 'T5 · 04/12' },
  { key: 'T6', label: 'T6 · 05/12' },
  { key: 'T7', label: 'T7 · 06/12' },
  { key: 'CN', label: 'CN · 07/12' },
];

const MATRIX_ROWS = [
  {
    name: 'Trần Hoàng Nam',
    role: 'Cửa hàng trưởng (Full-time) · Cafe Q1',
    segment: 'CAFE',
    branchId: 'br-cafe-q1',
    slots: ['Cố định 8h', 'Cố định 8h', 'Cố định 8h', 'Cố định 8h', 'Cố định 8h', 'Ca xoay chiều', 'Nghỉ tuần'],
  },
  {
    name: 'Nguyễn Minh Anh',
    role: 'Barista (Part-time) · Cafe Q1',
    segment: 'CAFE',
    branchId: 'br-cafe-q1',
    slots: ['Ca ngắn 07–11', 'Ca gãy 2 lượt', 'Ca ngắn 07–11', 'Ca mở tự nhận', 'Ca gãy 2 lượt', 'Ca đêm +30%', 'Ca ngắn 07–11'],
  },
  {
    name: 'Lê Văn Phòng',
    role: 'Kỹ sư (Full-time) · Văn phòng HQ',
    segment: 'OFFICE',
    branchId: 'br-office-hq',
    slots: ['Hành chính', 'Hành chính', 'Hành chính', 'Hành chính', 'Hành chính', 'Nghỉ tuần', 'Nghỉ tuần'],
  },
  {
    name: 'Đỗ Minh Quân',
    role: 'Vận hành IT (Giờ linh hoạt) · Văn phòng HQ',
    segment: 'OFFICE',
    branchId: 'br-office-hq',
    slots: ['Linh hoạt 8h', 'Linh hoạt 8h', 'Linh hoạt 8h', 'Linh hoạt 8h', 'Linh hoạt 8h', 'Nghỉ tuần', 'Nghỉ tuần'],
  },
];

export function RosterPanel({
  token,
  branches,
  userRole = 'MANAGER',
  orgType = 'HYBRID',
  selectedBranchId = 'ALL',
}: RosterPanelProps) {
  const canEditRoster = ['OWNER', 'ADMIN', 'HR', 'MANAGER', 'STORE_LEAD'].includes(
    userRole.toUpperCase()
  );
  const [shifts, setShifts] = useState<WorkShiftDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  const [newTitle, setNewTitle] = useState('Ca Hành Chính Chuẩn (08:00–17:30)');
  const [newBranchId, setNewBranchId] = useState(branches[0]?.id || 'br-office-hq');
  const [newShiftPattern, setNewShiftPattern] = useState('FIXED');
  const [newBreakPolicy, setNewBreakPolicy] = useState('FIXED_WINDOW');
  const [crossesMidnight, setCrossesMidnight] = useState(false);

  // Sync default template form & branch selection cleanly whenever orgType or branch filter changes
  useEffect(() => {
    const officeBranch = branches.find((b) => b.branchType === 'OFFICE' || b.id.includes('office')) || branches[0];
    const cafeBranch = branches.find((b) => b.branchType === 'CAFE' || b.id.includes('cafe')) || branches[0];
    const activeBranch = branches.find((b) => b.id === selectedBranchId) || (branches.length === 1 ? branches[0] : null);
    const isOfficeFocused =
      orgType === 'OFFICE' ||
      activeBranch?.branchType === 'OFFICE' ||
      (selectedBranchId !== 'ALL' && selectedBranchId.includes('office'));

    if (isOfficeFocused) {
      setNewBranchId(
        selectedBranchId !== 'ALL' ? selectedBranchId : officeBranch?.id || 'br-office-hq'
      );
      setNewShiftPattern('FIXED');
      setNewBreakPolicy('FIXED_WINDOW');
      setNewTitle('Ca Hành Chính Chuẩn (08:00–17:30)');
      setCrossesMidnight(false);
    } else if (orgType === 'CAFE' || activeBranch?.branchType === 'CAFE' || selectedBranchId.includes('cafe')) {
      setNewBranchId(
        selectedBranchId !== 'ALL' ? selectedBranchId : cafeBranch?.id || 'br-cafe-q1'
      );
      setNewShiftPattern('MINI_SHIFT');
      setNewBreakPolicy('FLEXIBLE_DURATION');
      setNewTitle('Ca Ngắn Cafe Sáng (07:00–11:00)');
      setCrossesMidnight(false);
    } else {
      setNewBranchId(
        selectedBranchId !== 'ALL' ? selectedBranchId : branches[0]?.id || 'br-cafe-q1'
      );
      setNewShiftPattern('ROTATING');
      setNewBreakPolicy('FLEXIBLE_DURATION');
      setNewTitle('Ca Xoay Tiêu Chuẩn 8h (06:00–14:00)');
      setCrossesMidnight(false);
    }
  }, [orgType, selectedBranchId, branches]);

  const loadShifts = useCallback(
    async (signal?: AbortSignal) => {
      setLoading(true);
      setError(null);
      try {
        const data = await webAdminApi.getUpcomingShifts(token, signal);
        setShifts(data);
      } catch (err) {
        if ((err as Error).name !== 'AbortError') {
          setError(err instanceof Error ? err.message : 'Không thể tải danh sách ca làm việc.');
        }
      } finally {
        setLoading(false);
      }
    },
    [token]
  );

  useEffect(() => {
    const controller = new AbortController();
    loadShifts(controller.signal);
    return () => controller.abort();
  }, [loadShifts]);

  const handleAddTemplate = (e: React.FormEvent) => {
    e.preventDefault();
    if (!canEditRoster || !newTitle.trim()) return;
    const created: WorkShiftDto = {
      id: `sh-custom-${Date.now()}`,
      branchId: newBranchId,
      title: newTitle.trim(),
      scheduledStartAt: crossesMidnight ? '2026-12-03T22:00:00+07:00' : '2026-12-03T13:00:00+07:00',
      scheduledEndAt: crossesMidnight ? '2026-12-04T06:00:00+07:00' : '2026-12-03T17:00:00+07:00',
      crossesMidnight,
      breakPolicy: newBreakPolicy,
      heartbeatEnabled: true,
      status: 'SCHEDULED',
    };
    setShifts((prev) => [created, ...prev]);
    setFeedback(`Đã thêm mẫu ca "${created.title}" vào lịch tuần.`);
  };

  const slotPillClass = (slot: string) => {
    if (slot.includes('đêm')) return 'bg-indigo-50 text-indigo-700 ring-1 ring-inset ring-indigo-200';
    if (slot.includes('Nghỉ')) return 'bg-zinc-100 text-zinc-400';
    if (slot.includes('Hành chính')) return 'bg-emerald-50 text-emerald-700 ring-1 ring-inset ring-emerald-200';
    return 'bg-teal-50 text-teal-800 ring-1 ring-inset ring-teal-200';
  };

  const allowedBranchIds = new Set(branches.map((b) => b.id));
  const visibleMatrixRows = MATRIX_ROWS.filter((row) => {
    if (allowedBranchIds.size > 0 && !allowedBranchIds.has(row.branchId)) return false;
    if (selectedBranchId !== 'ALL' && row.branchId !== selectedBranchId) return false;
    return orgType === 'HYBRID' || row.segment === orgType;
  });

  const scopedShifts = shifts.filter((shift) => {
    if (shift.branchId && allowedBranchIds.size > 0 && !allowedBranchIds.has(shift.branchId)) return false;
    if (selectedBranchId !== 'ALL' && shift.branchId && shift.branchId !== selectedBranchId) return false;
    return true;
  });

  const rosterSubtitle =
    orgType === 'OFFICE'
      ? 'Khối Văn phòng: hỗ trợ Ca hành chính, Giờ linh hoạt (Flextime) & Thực tập sinh'
      : orgType === 'CAFE'
        ? 'Quán Cafe / F&B: hỗ trợ cả Ca cố định 8h (Full-time) lẫn Ca xoay, Ca gãy, Ca ngắn 4h–6h & Ca mở'
        : 'Hỗ trợ đủ 6 mô hình ca: Cố định, Ca xoay, Ca gãy, Ca ngắn 4h–6h, Ca mở & Giờ linh hoạt';

  return (
    <div className="space-y-6">
      {feedback && <StateNotice kind="success" message={feedback} />}
      {error && <StateNotice kind="error" message={error} onRetry={() => loadShifts()} />}

      {/* Weekly Roster Matrix */}
      <Card
        title="Bảng xếp ca tuần (01/12 – 07/12/2026)"
        subtitle={rosterSubtitle}
        action={
          <button
            type="button"
            onClick={() => loadShifts()}
            className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl border border-zinc-200 bg-white px-3 py-2 text-xs font-semibold text-zinc-700 hover:bg-zinc-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} aria-hidden="true" />
            Đồng bộ lịch
          </button>
        }
      >
        <div className="overflow-x-auto rounded-xl border border-zinc-200">
          <table className="w-full min-w-[780px] border-collapse text-left text-xs">
            <thead className="bg-zinc-50 text-zinc-500">
              <tr>
                <th className="border-b border-zinc-200 px-4 py-3 font-semibold">Nhân sự</th>
                {WEEK_DAYS.map((day) => (
                  <th key={day.key} className="border-b border-zinc-200 px-3 py-3 text-center font-semibold">
                    {day.label}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-zinc-100 bg-white">
              {visibleMatrixRows.map((row) => (
                <tr key={row.name} className="hover:bg-zinc-50/70">
                  <td className="px-4 py-3.5">
                    <p className="font-semibold text-zinc-950">{row.name}</p>
                    <p className="mt-0.5 text-[11px] text-zinc-500">{row.role}</p>
                  </td>
                  {row.slots.map((slot, idx) => (
                    <td key={`${row.name}-${idx}`} className="px-2 py-3 text-center">
                      <span
                        className={`inline-block rounded-lg px-2.5 py-1.5 text-[11px] font-semibold ${slotPillClass(slot)}`}
                      >
                        {slot}
                      </span>
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Card>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* Quick Shift Template Creator */}
        <Card
          className="lg:col-span-5"
          title="Tạo mẫu ca làm việc mới"
          subtitle="Hỗ trợ linh hoạt ca gãy, nghỉ trưa cố định và ca đêm qua 00:00"
        >
          <form onSubmit={handleAddTemplate} className="space-y-4">
            <div>
              <label htmlFor="shift-title" className="block text-xs font-semibold text-zinc-700">
                Tên ca làm việc
              </label>
              <input
                id="shift-title"
                type="text"
                value={newTitle}
                onChange={(e) => setNewTitle(e.target.value)}
                required
                className="mt-1.5 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2.5 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
              />
            </div>

            <div>
              <label htmlFor="shift-branch" className="block text-xs font-semibold text-zinc-700">
                Chi nhánh áp dụng
              </label>
              <select
                id="shift-branch"
                value={newBranchId}
                onChange={(e) => setNewBranchId(e.target.value)}
                className="mt-1.5 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2.5 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
              >
                {branches.map((b) => (
                  <option key={b.id} value={b.id}>
                    {b.name}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label htmlFor="shift-pattern" className="block text-xs font-semibold text-zinc-700">
                Loại mô hình ca làm việc
              </label>
              <select
                id="shift-pattern"
                value={newShiftPattern}
                onChange={(e) => {
                  const p = e.target.value;
                  setNewShiftPattern(p);
                  setNewTitle(formatShiftPatternLabel(p));
                }}
                className="mt-1.5 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2.5 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
              >
                <option value="FIXED">Ca cố định / Hành chính (8h)</option>
                <option value="ROTATING">Ca xoay (Sáng / Chiều / Đêm)</option>
                <option value="SPLIT_SHIFT">Ca gãy (2 phân đoạn tách giờ)</option>
                <option value="MINI_SHIFT">Ca ngắn tự chọn (4h–6h)</option>
                <option value="OPEN_SHIFT">Ca mở (Nhân viên rảnh bấm nhận)</option>
                <option value="FLEXTIME">Giờ linh hoạt (Flextime)</option>
              </select>
            </div>

            <div>
              <label htmlFor="shift-break" className="block text-xs font-semibold text-zinc-700">
                Chính sách nghỉ giữa ca
              </label>
              <select
                id="shift-break"
                value={newBreakPolicy}
                onChange={(e) => setNewBreakPolicy(e.target.value)}
                className="mt-1.5 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2.5 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
              >
                <option value="NONE">Ca ngắn không tính nghỉ giữa ca</option>
                <option value="FLEXIBLE_DURATION">Nghỉ linh hoạt (Bắt đầu / Kết thúc nghỉ)</option>
                <option value="FIXED_WINDOW">Nghỉ trưa cố định (12:00 – 13:30)</option>
              </select>
            </div>

            <label className="flex cursor-pointer items-center gap-2.5 rounded-xl border border-zinc-200 bg-zinc-50 px-3.5 py-2.5 text-xs font-medium text-zinc-700">
              <input
                type="checkbox"
                checked={crossesMidnight}
                onChange={(e) => setCrossesMidnight(e.target.checked)}
                className="h-4 w-4 rounded border-zinc-300 text-teal-600 focus:ring-teal-600"
              />
              <Moon className="h-4 w-4 text-indigo-600" aria-hidden="true" />
              Ca đêm xuyên qua 00:00 (tự động tính phụ cấp +30%)
            </label>

            <button
              type="submit"
              disabled={!canEditRoster}
              className="inline-flex w-full cursor-pointer items-center justify-center gap-2 rounded-xl bg-teal-600 px-4 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-teal-700 disabled:cursor-not-allowed disabled:opacity-60"
            >
              <Plus className="h-4 w-4" aria-hidden="true" />
              Thêm mẫu ca vào danh sách
            </button>
          </form>
        </Card>

        {/* Active Shifts from Backend */}
        <Card
          className="lg:col-span-7"
          title={`Danh sách ca đang hoạt động (${scopedShifts.length})`}
          subtitle="Tải trực tiếp từ máy chủ và đồng bộ xuống Room DB của ứng dụng Android"
        >
          {loading ? (
            <StateNotice kind="loading" message="Đang tải danh sách ca từ máy chủ..." />
          ) : scopedShifts.length === 0 ? (
            <StateNotice kind="empty" message="Chưa có ca làm việc nào ở chi nhánh / mô hình đang lọc." />
          ) : (
            <div className="space-y-3">
              {scopedShifts.map((shift) => (
                <div
                  key={shift.id}
                  className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-zinc-200 bg-white p-4 transition-colors hover:border-teal-200"
                >
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <CalendarDays className="h-4 w-4 text-teal-600" aria-hidden="true" />
                      <p className="text-sm font-semibold text-zinc-950">{shift.title}</p>
                      {shift.crossesMidnight && <StatusBadge label="Ca đêm +30%" tone="teal" />}
                    </div>
                    <p className="mt-1 flex items-center gap-1.5 text-xs text-zinc-500">
                      <Clock className="h-3.5 w-3.5" aria-hidden="true" />
                      {formatBreakPolicyLabel(shift.breakPolicy)}
                    </p>
                  </div>
                  <div className="flex items-center gap-2">
                    {shift.heartbeatEnabled && (
                      <span className="inline-flex items-center gap-1 rounded-full bg-zinc-100 px-2.5 py-1 text-[11px] font-medium text-zinc-600">
                        <Sparkles className="h-3 w-3 text-teal-600" aria-hidden="true" />
                        Giám sát hiện diện
                      </span>
                    )}
                    <StatusBadge label="Đã phân ca" tone="success" />
                  </div>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}
