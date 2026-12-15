'use client';

import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { CalendarDays, Clock, Moon, Plus, RefreshCw, Sparkles, UserCheck } from 'lucide-react';
import {
  BranchDto,
  ManagedUserDto,
  OrgType,
  ShiftTemplateDto,
  WorkShiftDto,
  webAdminApi,
} from '../../shared/api/client';
import { Card, StateNotice, StatusBadge } from '../../shared/ui/Primitives';
import {
  formatBreakPolicyLabel,
  formatRoleLabel,
  formatShiftPatternLabel,
} from '../../shared/utils/uxCopy';

interface RosterPanelProps {
  token: string;
  branches: BranchDto[];
  userRole?: string;
  orgType?: OrgType;
  selectedBranchId?: string;
}

const DAY_LABELS = ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN'];

function getCurrentWeekDates(): Array<{ key: string; isoDate: string; label: string }> {
  const now = new Date();
  const day = now.getDay();
  const diffToMonday = day === 0 ? -6 : 1 - day;
  const monday = new Date(now.getFullYear(), now.getMonth(), now.getDate() + diffToMonday);
  return DAY_LABELS.map((shortDay, idx) => {
    const d = new Date(monday.getFullYear(), monday.getMonth(), monday.getDate() + idx);
    const yyyy = d.getFullYear();
    const mm = String(d.getMonth() + 1).padStart(2, '0');
    const dd = String(d.getDate()).padStart(2, '0');
    return {
      key: `${yyyy}-${mm}-${dd}`,
      isoDate: `${yyyy}-${mm}-${dd}`,
      label: `${shortDay} · ${dd}/${mm}`,
    };
  });
}

function formatHm(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '--:--';
  return d.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' });
}

function toLocalDateKey(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  const yyyy = d.getFullYear();
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  const dd = String(d.getDate()).padStart(2, '0');
  return `${yyyy}-${mm}-${dd}`;
}

function addDaysIso(isoDate: string, days: number): string {
  const [y, m, d] = isoDate.split('-').map(Number);
  const dt = new Date(y, m - 1, d + days);
  return `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, '0')}-${String(dt.getDate()).padStart(2, '0')}`;
}

export function RosterPanel({
  token,
  branches,
  userRole = 'MANAGER',
  orgType = 'HYBRID',
  selectedBranchId = 'ALL',
}: RosterPanelProps) {
  const canEditRoster = ['OWNER', 'ADMIN', 'HR', 'MANAGER'].includes(userRole.toUpperCase());
  const weekDays = useMemo(() => getCurrentWeekDates(), []);
  const todayIso = useMemo(() => toLocalDateKey(new Date().toISOString()), []);

  const [templates, setTemplates] = useState<ShiftTemplateDto[]>([]);
  const [shifts, setShifts] = useState<WorkShiftDto[]>([]);
  const [users, setUsers] = useState<ManagedUserDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [savingTemplate, setSavingTemplate] = useState(false);
  const [assigning, setAssigning] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  // Template creator state
  const [newTitle, setNewTitle] = useState('Ca Hành Chính Chuẩn');
  const [newBranchId, setNewBranchId] = useState(branches[0]?.id || '');
  const [newShiftPattern, setNewShiftPattern] = useState('FIXED');
  const [newBreakPolicy, setNewBreakPolicy] = useState('FIXED_WINDOW');
  const [newStartTime, setNewStartTime] = useState('08:00');
  const [newEndTime, setNewEndTime] = useState('17:30');
  const [minRestMinutes, setMinRestMinutes] = useState(480);
  const [crossesMidnight, setCrossesMidnight] = useState(false);

  // Shift assignment state
  const [assignUserId, setAssignUserId] = useState('');
  const [assignTemplateId, setAssignTemplateId] = useState('');
  const [assignDate, setAssignDate] = useState(todayIso);
  const [splitSeg1Start, setSplitSeg1Start] = useState('07:00');
  const [splitSeg1End, setSplitSeg1End] = useState('11:00');
  const [splitSeg2Start, setSplitSeg2Start] = useState('17:00');
  const [splitSeg2End, setSplitSeg2End] = useState('21:00');

  const visibleBranches = useMemo(() => {
    if (selectedBranchId !== 'ALL') {
      return branches.filter((b) => b.id === selectedBranchId);
    }
    return branches;
  }, [branches, selectedBranchId]);

  useEffect(() => {
    const officeBranch = branches.find((b) => b.branchType === 'OFFICE') || branches[0];
    const cafeBranch = branches.find((b) => b.branchType === 'CAFE') || branches[0];
    const activeBranch =
      branches.find((b) => b.id === selectedBranchId) || (branches.length === 1 ? branches[0] : null);
    const isOfficeFocused = orgType === 'OFFICE' || activeBranch?.branchType === 'OFFICE';

    if (isOfficeFocused) {
      setNewBranchId(selectedBranchId !== 'ALL' ? selectedBranchId : officeBranch?.id || '');
      setNewShiftPattern('FIXED');
      setNewBreakPolicy('FIXED_WINDOW');
      setNewTitle('Ca Hành Chính Chuẩn');
      setNewStartTime('08:00');
      setNewEndTime('17:30');
      setCrossesMidnight(false);
    } else if (orgType === 'CAFE' || activeBranch?.branchType === 'CAFE') {
      setNewBranchId(selectedBranchId !== 'ALL' ? selectedBranchId : cafeBranch?.id || '');
      setNewShiftPattern('MINI_SHIFT');
      setNewBreakPolicy('NONE');
      setNewTitle('Ca Ngắn Cafe Sáng');
      setNewStartTime('07:00');
      setNewEndTime('11:00');
      setCrossesMidnight(false);
    } else {
      setNewBranchId(selectedBranchId !== 'ALL' ? selectedBranchId : branches[0]?.id || '');
      setNewShiftPattern('ROTATING');
      setNewBreakPolicy('FLEXIBLE_DURATION');
      setNewTitle('Ca Xoay Tiêu Chuẩn');
      setNewStartTime('06:00');
      setNewEndTime('14:00');
      setCrossesMidnight(false);
    }
  }, [orgType, selectedBranchId, branches]);

  const loadRosterData = useCallback(
    async (signal?: AbortSignal) => {
      setLoading(true);
      setError(null);
      try {
        const [tplList, userList] = await Promise.all([
          webAdminApi.getShiftTemplates(token, selectedBranchId, signal).catch(() => []),
          webAdminApi.getUsers(token, signal).catch(() => []),
        ]);

        const branchShiftLists = await Promise.all(
          visibleBranches.map((b) =>
            webAdminApi.getBranchShifts(token, b.id, signal).catch(() => [])
          )
        );
        const mergedShifts = branchShiftLists.flat();

        setTemplates(tplList);
        setUsers(userList.filter((u) => u.active));
        setShifts(mergedShifts);

        if (tplList.length > 0) {
          setAssignTemplateId((prev) => (tplList.some((t) => t.id === prev) ? prev : tplList[0].id));
        }
        const activeUsers = userList.filter((u) => u.active);
        if (activeUsers.length > 0) {
          setAssignUserId((prev) => (activeUsers.some((u) => u.id === prev) ? prev : activeUsers[0].id));
        }
      } catch (err) {
        if ((err as Error).name !== 'AbortError') {
          setError(err instanceof Error ? err.message : 'Không thể tải dữ liệu lịch phân ca.');
        }
      } finally {
        setLoading(false);
      }
    },
    [token, selectedBranchId, visibleBranches]
  );

  useEffect(() => {
    const controller = new AbortController();
    loadRosterData(controller.signal);
    return () => controller.abort();
  }, [loadRosterData]);

  const handleAddTemplate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!canEditRoster || !newTitle.trim()) return;
    setSavingTemplate(true);
    setError(null);
    setFeedback(null);

    const startTime = newStartTime.length === 5 ? `${newStartTime}:00` : newStartTime;
    const endTime = newEndTime.length === 5 ? `${newEndTime}:00` : newEndTime;
    const selectedBranch = branches.find((b) => b.id === newBranchId);

    try {
      const tpl = await webAdminApi.createShiftTemplate(token, {
        name: newTitle.trim(),
        branchId: newBranchId || undefined,
        branchType: selectedBranch?.branchType,
        shiftPattern: newShiftPattern,
        minRestMinutesBetweenShifts: minRestMinutes,
        startTime,
        endTime,
        crossesMidnight,
        breakPolicy: newBreakPolicy,
        breakStartTime: newBreakPolicy === 'FIXED_WINDOW' ? '12:00:00' : undefined,
        breakEndTime: newBreakPolicy === 'FIXED_WINDOW' ? '13:30:00' : undefined,
        heartbeatEnabled: true,
        heartbeatIntervalMinutes: 3,
      });
      setTemplates((prev) => [...prev, tpl]);
      setAssignTemplateId(tpl.id);
      setFeedback(`Đã lưu mẫu ca "${tpl.name}" (${formatShiftPatternLabel(tpl.shiftPattern)}) vào hệ thống.`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể lưu mẫu ca mới.');
    } finally {
      setSavingTemplate(false);
    }
  };

  const handleAssignShift = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!canEditRoster || !assignUserId || !assignTemplateId || !assignDate) return;
    const tpl = templates.find((t) => t.id === assignTemplateId);
    const targetUser = users.find((u) => u.id === assignUserId);
    if (!tpl || !targetUser) return;

    const targetBranchId =
      tpl.branchId ||
      (selectedBranchId !== 'ALL' ? selectedBranchId : targetUser.defaultBranchId || branches[0]?.id);
    if (!targetBranchId) {
      setError('Không xác định được chi nhánh để phân ca.');
      return;
    }

    setAssigning(true);
    setError(null);
    setFeedback(null);
    try {
      const startTime = tpl.startTime.slice(0, 5);
      const endTime = tpl.endTime.slice(0, 5);
      const endDate = tpl.crossesMidnight ? addDaysIso(assignDate, 1) : assignDate;
      const scheduledStartAt = new Date(`${assignDate}T${startTime}:00+07:00`).toISOString();
      const scheduledEndAt = new Date(`${endDate}T${endTime}:00+07:00`).toISOString();

      const created = await webAdminApi.bulkAssignRoster(token, [
        {
          userId: targetUser.id,
          branchId: targetBranchId,
          shiftTemplateId: tpl.id,
          scheduledStartAt,
          scheduledEndAt,
        },
      ]);
      setShifts((prev) => [...prev, ...created]);
      setFeedback(`Đã phân "${tpl.name}" ngày ${assignDate} cho ${targetUser.fullName}.`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể phân ca cho nhân sự này.');
    } finally {
      setAssigning(false);
    }
  };

  const handleAssignSplitShift = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!canEditRoster || !assignUserId || !assignDate) return;
    const targetUser = users.find((u) => u.id === assignUserId);
    if (!targetUser) return;
    const targetBranchId =
      selectedBranchId !== 'ALL' ? selectedBranchId : targetUser.defaultBranchId || branches[0]?.id;
    if (!targetBranchId) return;
    setAssigning(true);
    setError(null);
    setFeedback(null);
    try {
      const s1Start = new Date(`${assignDate}T${splitSeg1Start}:00+07:00`).toISOString();
      const s1End = new Date(`${assignDate}T${splitSeg1End}:00+07:00`).toISOString();
      const s2Start = new Date(`${assignDate}T${splitSeg2Start}:00+07:00`).toISOString();
      const s2End = new Date(`${assignDate}T${splitSeg2End}:00+07:00`).toISOString();
      const created = await webAdminApi.assignSplitShift(token, {
        userId: targetUser.id,
        branchId: targetBranchId,
        segment1StartAt: s1Start,
        segment1EndAt: s1End,
        segment2StartAt: s2Start,
        segment2EndAt: s2End,
      });
      setShifts((prev) => [...prev, ...created]);
      setFeedback(
        `Đã xếp Ca Gãy (${splitSeg1Start}–${splitSeg1End} & ${splitSeg2Start}–${splitSeg2End}) ngày ${assignDate} cho ${targetUser.fullName}.`
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể xếp ca gãy 2 khung giờ.');
    } finally {
      setAssigning(false);
    }
  };

  const allowedBranchIds = new Set(visibleBranches.map((b) => b.id));
  const scopedUsers = users.filter(
    (u) => !u.defaultBranchId || allowedBranchIds.size === 0 || allowedBranchIds.has(u.defaultBranchId)
  );
  const branchNames = useMemo(
    () => new Map(branches.map((b) => [b.id, b.name])),
    [branches]
  );

  const shiftsByUserAndDay = useMemo(() => {
    const map = new Map<string, WorkShiftDto[]>();
    for (const s of shifts) {
      if (!s.userId) continue;
      const dayKey = toLocalDateKey(s.scheduledStartAt);
      const composite = `${s.userId}__${dayKey}`;
      const list = map.get(composite) || [];
      list.push(s);
      map.set(composite, list);
    }
    return map;
  }, [shifts]);

  const rosterSubtitle =
    orgType === 'OFFICE'
      ? 'Khối Văn phòng: hỗ trợ Ca hành chính, Giờ linh hoạt & Thực tập sinh'
      : orgType === 'CAFE'
        ? 'Quán Cafe / F&B: hỗ trợ Ca cố định 8h, Ca xoay, Ca gãy, Ca ngắn 4h–6h & Ca mở'
        : 'Hỗ trợ đủ 6 mô hình ca: Cố định, Ca xoay, Ca gãy, Ca ngắn 4h–6h, Ca mở & Giờ linh hoạt';

  return (
    <div className="space-y-6">
      {feedback && <StateNotice kind="success" message={feedback} />}
      {error && <StateNotice kind="error" message={error} onRetry={() => loadRosterData()} />}

      {/* Real Dynamic Weekly Roster Matrix */}
      <Card
        title={`Bảng xếp ca tuần (${weekDays[0].label.split(' · ')[1]} – ${weekDays[6].label.split(' · ')[1]})`}
        subtitle={rosterSubtitle}
        action={
          <button
            type="button"
            onClick={() => loadRosterData()}
            className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl border border-zinc-200 bg-white px-3 py-2 text-xs font-semibold text-zinc-700 hover:bg-zinc-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} aria-hidden="true" />
            Đồng bộ lịch
          </button>
        }
      >
        {loading ? (
          <StateNotice kind="loading" message="Đang tải bảng phân ca tuần từ hệ thống..." />
        ) : scopedUsers.length === 0 ? (
          <StateNotice kind="empty" message="Chưa có nhân sự hoạt động ở phạm vi chi nhánh đang lọc." />
        ) : (
          <div className="overflow-x-auto rounded-xl border border-zinc-200">
            <table className="w-full min-w-[780px] border-collapse text-left text-xs">
              <thead className="bg-zinc-50 text-zinc-500">
                <tr>
                  <th className="border-b border-zinc-200 px-4 py-3 font-semibold">Nhân sự</th>
                  {weekDays.map((day) => (
                    <th key={day.key} className="border-b border-zinc-200 px-3 py-3 text-center font-semibold">
                      {day.label}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-zinc-100 bg-white">
                {scopedUsers.map((u) => (
                  <tr key={u.id} className="hover:bg-zinc-50/70">
                    <td className="px-4 py-3.5">
                      <p className="font-semibold text-zinc-950">{u.fullName}</p>
                      <p className="mt-0.5 text-[11px] text-zinc-500">
                        {formatRoleLabel(u.role)} · {u.defaultBranchName || 'Toàn hệ thống'}
                      </p>
                    </td>
                    {weekDays.map((day) => {
                      const dayShifts = shiftsByUserAndDay.get(`${u.id}__${day.key}`) || [];
                      return (
                        <td key={`${u.id}-${day.key}`} className="px-2 py-3 text-center align-top">
                          {dayShifts.length === 0 ? (
                            <span className="inline-block rounded-lg bg-zinc-100 px-2.5 py-1.5 text-[11px] font-medium text-zinc-400">
                              Chưa phân ca
                            </span>
                          ) : (
                            <div className="space-y-1">
                              {dayShifts.map((ds) => (
                                <span
                                  key={ds.id}
                                  className={`block rounded-lg px-2 py-1 text-[11px] font-semibold ${
                                    ds.crossesMidnight
                                      ? 'bg-indigo-50 text-indigo-700 ring-1 ring-inset ring-indigo-200'
                                      : 'bg-teal-50 text-teal-800 ring-1 ring-inset ring-teal-200'
                                  }`}
                                >
                                  {formatHm(ds.scheduledStartAt)}–{formatHm(ds.scheduledEndAt)}
                                </span>
                              ))}
                            </div>
                          )}
                        </td>
                      );
                    })}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* Form 1: Shift Template Creator */}
        <Card
          className="lg:col-span-5"
          title="Tạo mẫu ca làm việc mới"
          subtitle="Lưu trực tiếp mẫu ca cùng quy tắc nghỉ giữa ca và chống xếp ca sát giờ"
        >
          <form onSubmit={handleAddTemplate} className="space-y-3.5">
            <div>
              <label htmlFor="shift-title" className="block text-xs font-semibold text-zinc-700">
                Tên mẫu ca làm việc
              </label>
              <input
                id="shift-title"
                type="text"
                value={newTitle}
                onChange={(e) => setNewTitle(e.target.value)}
                required
                className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
              />
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div>
                <label htmlFor="shift-branch" className="block text-xs font-semibold text-zinc-700">
                  Chi nhánh áp dụng
                </label>
                <select
                  id="shift-branch"
                  value={newBranchId}
                  onChange={(e) => setNewBranchId(e.target.value)}
                  className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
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
                  Mô hình ca
                </label>
                <select
                  id="shift-pattern"
                  value={newShiftPattern}
                  onChange={(e) => setNewShiftPattern(e.target.value)}
                  className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                >
                  <option value="FIXED">Ca cố định / Hành chính</option>
                  <option value="ROTATING">Ca xoay</option>
                  <option value="SPLIT_SHIFT">Ca gãy (2 phân đoạn)</option>
                  <option value="MINI_SHIFT">Ca ngắn (4h–6h)</option>
                  <option value="OPEN_SHIFT">Ca mở tự nhận</option>
                  <option value="FLEXTIME">Giờ linh hoạt</option>
                </select>
              </div>
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label htmlFor="shift-start" className="block text-xs font-semibold text-zinc-700">
                  Giờ bắt đầu
                </label>
                <input
                  id="shift-start"
                  type="time"
                  required
                  value={newStartTime}
                  onChange={(e) => setNewStartTime(e.target.value)}
                  className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm tabular-nums text-zinc-950"
                />
              </div>
              <div>
                <label htmlFor="shift-end" className="block text-xs font-semibold text-zinc-700">
                  Giờ kết thúc
                </label>
                <input
                  id="shift-end"
                  type="time"
                  required
                  value={newEndTime}
                  onChange={(e) => setNewEndTime(e.target.value)}
                  className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm tabular-nums text-zinc-950"
                />
              </div>
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div>
                <label htmlFor="shift-break" className="block text-xs font-semibold text-zinc-700">
                  Chính sách nghỉ giữa ca
                </label>
                <select
                  id="shift-break"
                  value={newBreakPolicy}
                  onChange={(e) => setNewBreakPolicy(e.target.value)}
                  className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm text-zinc-950"
                >
                  <option value="NONE">Không nghỉ giữa ca</option>
                  <option value="FLEXIBLE_DURATION">Nghỉ linh hoạt</option>
                  <option value="FIXED_WINDOW">Nghỉ trưa cố định (12:00–13:30)</option>
                </select>
              </div>
              <div>
                <label htmlFor="shift-rest" className="block text-xs font-semibold text-zinc-700">
                  Nghỉ tối thiểu giữa 2 ca (phút)
                </label>
                <input
                  id="shift-rest"
                  type="number"
                  min={0}
                  max={1440}
                  value={minRestMinutes}
                  onChange={(e) => setMinRestMinutes(Number(e.target.value))}
                  className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm tabular-nums text-zinc-950"
                />
              </div>
            </div>

            <label className="flex cursor-pointer items-center gap-2.5 rounded-xl border border-zinc-200 bg-zinc-50 px-3.5 py-2.5 text-xs font-medium text-zinc-700">
              <input
                type="checkbox"
                checked={crossesMidnight}
                onChange={(e) => {
                  const checked = e.target.checked;
                  setCrossesMidnight(checked);
                  if (checked) {
                    setNewStartTime('22:00');
                    setNewEndTime('06:00');
                  }
                }}
                className="h-4 w-4 rounded border-zinc-300 text-teal-600 focus:ring-teal-600"
              />
              <Moon className="h-4 w-4 text-indigo-600" aria-hidden="true" />
              Ca đêm xuyên qua 00:00 (tự động tính phụ cấp +30%)
            </label>

            <button
              type="submit"
              disabled={!canEditRoster || savingTemplate}
              className="inline-flex w-full cursor-pointer items-center justify-center gap-2 rounded-xl bg-teal-600 px-4 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-teal-700 disabled:cursor-not-allowed disabled:opacity-60"
            >
              <Plus className="h-4 w-4" aria-hidden="true" />
              {savingTemplate ? 'Đang lưu mẫu ca...' : 'Lưu mẫu ca mới'}
            </button>
          </form>
        </Card>

        {/* Right Column: Assign Shift Form + Templates & Assigned Shifts */}
        <div className="space-y-6 lg:col-span-7">
          {canEditRoster && (
            <Card
              title="Phân ca làm việc cho nhân sự"
              subtitle="Tự động kiểm tra chống trùng giờ và khoảng nghỉ tối thiểu giữa hai ca"
            >
              <form onSubmit={handleAssignShift} className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <div>
                  <label htmlFor="assign-user" className="block text-xs font-semibold text-zinc-700">
                    Nhân sự nhận ca
                  </label>
                  <select
                    id="assign-user"
                    value={assignUserId}
                    onChange={(e) => setAssignUserId(e.target.value)}
                    required
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm text-zinc-950"
                  >
                    {scopedUsers.map((u) => (
                      <option key={u.id} value={u.id}>
                        {u.fullName} ({u.employeeCode})
                      </option>
                    ))}
                  </select>
                </div>

                <div>
                  <label htmlFor="assign-template" className="block text-xs font-semibold text-zinc-700">
                    Mẫu ca áp dụng
                  </label>
                  <select
                    id="assign-template"
                    value={assignTemplateId}
                    onChange={(e) => setAssignTemplateId(e.target.value)}
                    required
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm text-zinc-950"
                  >
                    {templates.map((t) => (
                      <option key={t.id} value={t.id}>
                        {t.name} ({t.startTime.slice(0, 5)}–{t.endTime.slice(0, 5)})
                      </option>
                    ))}
                  </select>
                </div>

                <div>
                  <label htmlFor="assign-date" className="block text-xs font-semibold text-zinc-700">
                    Ngày làm việc
                  </label>
                  <input
                    id="assign-date"
                    type="date"
                    required
                    value={assignDate}
                    onChange={(e) => setAssignDate(e.target.value)}
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm tabular-nums text-zinc-950"
                  />
                </div>

                <div className="flex items-end">
                  <button
                    type="submit"
                    disabled={assigning || templates.length === 0 || scopedUsers.length === 0}
                    className="inline-flex w-full cursor-pointer items-center justify-center gap-2 rounded-xl bg-zinc-950 px-4 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-zinc-800 disabled:opacity-50"
                  >
                    <UserCheck className="h-4 w-4" aria-hidden="true" />
                    {assigning ? 'Đang phân ca...' : 'Xác nhận phân ca'}
                  </button>
                </div>
              </form>
            </Card>
          )}

          {canEditRoster && (
            <Card
              title="Xếp Ca Gãy Cafe (2 khung giờ tùy chỉnh trong ngày)"
              subtitle="Tự động tạo 2 phân đoạn liên kết chung một nhóm ca gãy và kiểm tra chống trùng giờ"
            >
              <form onSubmit={handleAssignSplitShift} className="grid grid-cols-2 gap-3 sm:grid-cols-5">
                <div>
                  <label htmlFor="sp-s1" className="block text-[11px] font-semibold text-zinc-600">
                    Khung 1 từ
                  </label>
                  <input
                    id="sp-s1"
                    type="time"
                    value={splitSeg1Start}
                    onChange={(e) => setSplitSeg1Start(e.target.value)}
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50 px-2.5 py-2 text-xs"
                  />
                </div>
                <div>
                  <label htmlFor="sp-e1" className="block text-[11px] font-semibold text-zinc-600">
                    Khung 1 đến
                  </label>
                  <input
                    id="sp-e1"
                    type="time"
                    value={splitSeg1End}
                    onChange={(e) => setSplitSeg1End(e.target.value)}
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50 px-2.5 py-2 text-xs"
                  />
                </div>
                <div>
                  <label htmlFor="sp-s2" className="block text-[11px] font-semibold text-zinc-600">
                    Khung 2 từ
                  </label>
                  <input
                    id="sp-s2"
                    type="time"
                    value={splitSeg2Start}
                    onChange={(e) => setSplitSeg2Start(e.target.value)}
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50 px-2.5 py-2 text-xs"
                  />
                </div>
                <div>
                  <label htmlFor="sp-e2" className="block text-[11px] font-semibold text-zinc-600">
                    Khung 2 đến
                  </label>
                  <input
                    id="sp-e2"
                    type="time"
                    value={splitSeg2End}
                    onChange={(e) => setSplitSeg2End(e.target.value)}
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50 px-2.5 py-2 text-xs"
                  />
                </div>
                <div className="col-span-2 flex items-end sm:col-span-1">
                  <button
                    type="submit"
                    disabled={assigning || scopedUsers.length === 0}
                    className="inline-flex w-full cursor-pointer items-center justify-center rounded-xl bg-teal-600 px-3 py-2 text-xs font-semibold text-white hover:bg-teal-700 disabled:opacity-50"
                  >
                    Xếp ca gãy
                  </button>
                </div>
              </form>
            </Card>
          )}

          {/* Saved Templates & Active Shifts */}
          <Card
            title={`Mẫu ca (${templates.length}) & Ca đã phân (${shifts.length})`}
            subtitle="Dữ liệu đồng bộ trực tiếp từ hệ thống tới ứng dụng di động nhân viên"
          >
            {loading ? (
              <StateNotice kind="loading" message="Đang tải danh sách mẫu ca và ca làm việc..." />
            ) : templates.length === 0 && shifts.length === 0 ? (
              <StateNotice kind="empty" message="Chưa có mẫu ca hoặc lịch phân ca nào." />
            ) : (
              <div className="space-y-3">
                {templates.map((tpl) => (
                  <div
                    key={tpl.id}
                    className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-zinc-200 bg-zinc-50/50 p-3.5"
                  >
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <CalendarDays className="h-4 w-4 text-teal-600" aria-hidden="true" />
                        <p className="text-sm font-semibold text-zinc-950">{tpl.name}</p>
                        <StatusBadge label={formatShiftPatternLabel(tpl.shiftPattern)} tone="teal" />
                        {tpl.crossesMidnight && <StatusBadge label="Ca đêm +30%" tone="neutral" />}
                      </div>
                      <p className="mt-1 flex items-center gap-1.5 text-xs text-zinc-500">
                        <Clock className="h-3.5 w-3.5" aria-hidden="true" />
                        {tpl.startTime.slice(0, 5)} – {tpl.endTime.slice(0, 5)} ·{' '}
                        {formatBreakPolicyLabel(tpl.breakPolicy)}
                        {tpl.branchId ? ` · ${branchNames.get(tpl.branchId) || ''}` : ''}
                      </p>
                    </div>
                    {tpl.heartbeatEnabled && (
                      <span className="inline-flex items-center gap-1 rounded-full bg-white px-2.5 py-1 text-[11px] font-medium text-zinc-600 ring-1 ring-inset ring-zinc-200">
                        <Sparkles className="h-3 w-3 text-teal-600" aria-hidden="true" />
                        Giám sát hiện diện
                      </span>
                    )}
                  </div>
                ))}

                {shifts.slice(0, 10).map((shift) => (
                  <div
                    key={shift.id}
                    className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-zinc-200 bg-white p-3.5"
                  >
                    <div className="min-w-0">
                      <p className="text-sm font-semibold text-zinc-950">
                        {shift.employeeName || 'Nhân sự'} — {shift.title}
                        {shift.splitGroupId ? ' (Ca gãy)' : ''}
                      </p>
                      <p className="mt-0.5 text-xs text-zinc-500 tabular-nums">
                        {toLocalDateKey(shift.scheduledStartAt)} · {formatHm(shift.scheduledStartAt)} –{' '}
                        {formatHm(shift.scheduledEndAt)} · {branchNames.get(shift.branchId) || ''}
                      </p>
                    </div>
                    <StatusBadge label="Đã phân ca" tone="success" />
                  </div>
                ))}
              </div>
            )}
          </Card>
        </div>
      </div>
    </div>
  );
}
