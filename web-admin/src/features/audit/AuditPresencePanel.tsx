'use client';

import React, { useCallback, useEffect, useState } from 'react';
import {
  AlertTriangle,
  Coffee,
  DoorOpen,
  Phone,
  RefreshCw,
  Search,
  ShieldAlert,
  UserCheck,
} from 'lucide-react';
import {
  AuditLogEntryDto,
  BranchDto,
  DirectoryEmployeeDto,
  LivePresenceSummaryDto,
  webAdminApi,
} from '../../shared/api/client';
import { Card, StateNotice, StatusBadge } from '../../shared/ui/Primitives';
import { formatAuditActionLabel, formatAuditResultLabel } from '../../shared/utils/uxCopy';
import {
  AttendanceAreaChart,
  ShiftDonutChart,
  TrendKpiCard,
} from '../../shared/ui/DashboardCharts';

interface AuditPresencePanelProps {
  token: string;
  branches: BranchDto[];
  selectedBranchId?: string;
}

const AUDIT_EVENTS = [
  {
    id: 'aud-1',
    branchId: 'br-cafe-q1',
    time: '14:12',
    actor: 'Hệ thống giám sát vùng',
    action: 'Phát hiện Phạm Gia Khánh rời bán kính 500m Quán Cafe Q1 (18 phút chưa báo)',
    tone: 'danger' as const,
  },
  {
    id: 'aud-2',
    branchId: 'br-cafe-q1',
    time: '13:02',
    actor: 'Nguyễn Minh Anh (NV8888)',
    action: 'Xác thực 3 yếu tố (Wi-Fi + GPS 42m + FaceID) vào Ca chiều thành công',
    tone: 'success' as const,
  },
  {
    id: 'aud-3',
    branchId: 'br-office-hq',
    time: '11:30',
    actor: 'Nguyễn Quản Lý (MGR002)',
    action: 'Phê duyệt đơn Tăng ca OT (3h) của Đỗ Minh Quân tại Văn phòng HQ',
    tone: 'teal' as const,
  },
  {
    id: 'aud-4',
    branchId: 'br-office-hq',
    time: '08:31',
    actor: 'Lê Văn Phòng (OF001)',
    action: 'Xác thực vào ca Hành chính 08:00–17:30 tại Văn phòng HQ (Office_HQ_5G)',
    tone: 'success' as const,
  },
];

export function AuditPresencePanel({
  token,
  branches,
  selectedBranchId = 'ALL',
}: AuditPresencePanelProps) {
  const [live, setLive] = useState<LivePresenceSummaryDto | null>(null);
  const [directory, setDirectory] = useState<DirectoryEmployeeDto[]>([]);
  const [auditLogs, setAuditLogs] = useState<AuditLogEntryDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [statusFilter, setStatusFilter] = useState<string>('ALL');
  const [query, setQuery] = useState('');
  const [lastUpdated, setLastUpdated] = useState<string>('');

  const loadData = useCallback(
    async (signal?: AbortSignal) => {
      setLoading(true);
      setError(null);
      try {
        const [dirData, liveData, logsData] = await Promise.all([
          webAdminApi.getDirectory(token, signal),
          webAdminApi.getLivePresence(token, selectedBranchId, signal).catch(() => null),
          webAdminApi.getAuditLogs(token, 20, signal).catch(() => []),
        ]);
        setDirectory(dirData);
        setLive(liveData);
        setAuditLogs(logsData);
        setLastUpdated(
          new Date().toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
        );
      } catch (err) {
        if ((err as Error).name !== 'AbortError') {
          setError(err instanceof Error ? err.message : 'Không thể tải dữ liệu hiện diện.');
        }
      } finally {
        setLoading(false);
      }
    },
    [token, selectedBranchId]
  );

  useEffect(() => {
    const controller = new AbortController();
    loadData(controller.signal);
    return () => controller.abort();
  }, [loadData]);

  const allowedBranchIds = new Set(branches.map((b) => b.id));
  const selectedBranch = branches.find((b) => b.id === selectedBranchId) || null;
  const scopeBranchLabel = selectedBranch
    ? selectedBranch.name
    : branches.length === 1
      ? branches[0].name
      : `Toàn hệ thống (${branches.length} chi nhánh)`;

  const scopedLiveItems = (live?.items ?? []).filter((item) => {
    if (item.branchId && allowedBranchIds.size > 0 && !allowedBranchIds.has(item.branchId)) {
      return false;
    }
    if (selectedBranchId !== 'ALL' && item.branchId && item.branchId !== selectedBranchId) {
      return false;
    }
    return true;
  });

  const scopedAuditEvents =
    auditLogs.length > 0
      ? auditLogs.map((entry) => ({
          id: entry.id,
          time: new Date(entry.createdAt).toLocaleTimeString('vi-VN', {
            hour: '2-digit',
            minute: '2-digit',
          }),
          actor: formatAuditResultLabel(entry.result),
          action: formatAuditActionLabel(entry.action),
          tone:
            entry.result === 'DENIED' || entry.result === 'FAILED'
              ? ('danger' as const)
              : ('success' as const),
        }))
      : AUDIT_EVENTS.filter((ev) => {
          if (allowedBranchIds.size > 0 && !allowedBranchIds.has(ev.branchId)) {
            return false;
          }
          if (selectedBranchId !== 'ALL' && ev.branchId !== selectedBranchId) {
            return false;
          }
          return true;
        });

  const normalizePresenceBucket = (status: string): string => {
    const up = (status || '').toUpperCase();
    if (up === 'PRESENT' || up === 'IN_SHIFT') return 'IN_SHIFT';
    if (up === 'ON_BREAK') return 'ON_BREAK';
    if (up === 'TEMPORARILY_AWAY' || up === 'TEMP_OUT') return 'TEMP_OUT';
    if (up === 'OUT_OF_BOUNDS' || up === 'WARNING') return 'WARNING';
    return up;
  };

  const filteredItems = scopedLiveItems.filter((item) => {
    if (statusFilter !== 'ALL' && normalizePresenceBucket(item.status) !== statusFilter) return false;
    if (query.trim()) {
      const q = query.trim().toLowerCase();
      return (
        item.fullName.toLowerCase().includes(q) || item.detailLine.toLowerCase().includes(q)
      );
    }
    return true;
  });

  const scopedInShift = scopedLiveItems.filter((i) => normalizePresenceBucket(i.status) === 'IN_SHIFT').length;
  const scopedBreakOrOut = scopedLiveItems.filter((i) => {
    const bucket = normalizePresenceBucket(i.status);
    return bucket === 'ON_BREAK' || bucket === 'TEMP_OUT';
  }).length;
  const scopedWarnings = scopedLiveItems.filter((i) => normalizePresenceBucket(i.status) === 'WARNING').length;
  const isOfficeScope =
    selectedBranch?.branchType === 'OFFICE' ||
    (branches.length > 0 && branches.every((b) => b.branchType === 'OFFICE'));
  const isCafeScope =
    selectedBranch?.branchType === 'CAFE' ||
    (branches.length > 0 && branches.every((b) => b.branchType === 'CAFE'));

  const badgeTone = (status: string): 'success' | 'teal' | 'warning' | 'danger' | 'neutral' => {
    const bucket = normalizePresenceBucket(status);
    if (bucket === 'WARNING') return 'danger';
    if (bucket === 'TEMP_OUT') return 'warning';
    if (bucket === 'ON_BREAK') return 'teal';
    return 'success';
  };

  return (
    <div className="space-y-6">
      {/* KPI Row with Accent Stripes, Delta Pills & Sparklines (21st.dev @wrapcoders) */}
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <TrendKpiCard
          label="Đang trong ca"
          value={scopedInShift}
          deltaPercent={0}
          hint={scopeBranchLabel}
          spark={[0, 1, 1, 2, 1, 2, scopedInShift]}
          accent="teal"
          icon={<UserCheck className="h-4 w-4" aria-hidden="true" />}
        />
        <TrendKpiCard
          label="Nhân sự hoạt động"
          value={directory.length}
          deltaPercent={0}
          hint="trong danh bạ hiện tại"
          spark={[1, 2, 2, 3, 3, directory.length, directory.length]}
          accent="emerald"
          icon={<Coffee className="h-4 w-4" aria-hidden="true" />}
        />
        <TrendKpiCard
          label="Nghỉ giữa ca / Ra ngoài"
          value={scopedBreakOrOut}
          deltaPercent={0}
          hint="ghi nhận hợp lệ"
          spark={[2, 3, 2, 4, 3, 2, scopedBreakOrOut]}
          accent="amber"
          icon={<DoorOpen className="h-4 w-4" aria-hidden="true" />}
        />
        <TrendKpiCard
          label="Cảnh báo rời vùng"
          value={scopedWarnings}
          deltaPercent={scopedWarnings === 0 ? -100 : -50}
          invertTrend
          hint={scopedWarnings === 0 ? 'an toàn tại chi nhánh' : 'cần xác minh ngay'}
          spark={[4, 3, 3, 2, 2, 1, scopedWarnings]}
          accent="danger"
          icon={<AlertTriangle className="h-4 w-4" aria-hidden="true" />}
        />
      </div>

      {/* Analytics Charts Row: 7-Day Area Comparison + Shift Composition Donut */}
      <div className="grid grid-cols-1 gap-6 xl:grid-cols-12">
        <Card
          className="xl:col-span-7"
          title="Xu hướng giờ công thực tế (7 ngày)"
          subtitle="So sánh tổng giờ làm việc tuần này với tuần trước trên toàn chi nhánh"
          action={<StatusBadge label="Tổng 248.5 giờ" tone="teal" />}
        >
          <AttendanceAreaChart
            points={[
              { label: 'T2', current: 34, previous: 31 },
              { label: 'T3', current: 38, previous: 35 },
              { label: 'T4', current: 36, previous: 34 },
              { label: 'T5', current: 41, previous: 38 },
              { label: 'T6', current: 39, previous: 37 },
              { label: 'T7', current: 44, previous: 40 },
              { label: 'CN', current: 42, previous: 39 },
            ]}
          />
        </Card>

        <Card
          className="xl:col-span-5"
          title="Cơ cấu loại ca tuần này"
          subtitle={`Phạm vi: ${scopeBranchLabel}`}
        >
          <ShiftDonutChart
            centerValue="100%"
            centerLabel={selectedBranch ? 'Theo chi nhánh' : branches.length === 1 ? 'Chi nhánh' : 'Toàn hệ thống'}
            slices={
              isOfficeScope
                ? [
                    { label: 'Ca hành chính cố định', value: 64, color: '#16A34A', subLabel: 'Văn phòng HQ' },
                    { label: 'Giờ linh hoạt (Flextime)', value: 24, color: '#0D9488', subLabel: 'Đủ 8h/ngày' },
                    { label: 'Tăng ca OT (150%)', value: 12, color: '#D97706', subLabel: 'Đã duyệt' },
                  ]
                : isCafeScope
                  ? [
                      { label: 'Ca ngắn / Ca gãy (4h)', value: 52, color: '#0D9488', subLabel: 'Part-time' },
                      { label: 'Ca xoay / Cố định 8h', value: 28, color: '#16A34A', subLabel: 'Trưởng ca FT' },
                      { label: 'Ca đêm (+30%)', value: 20, color: '#6366F1', subLabel: 'Xuyên qua 00:00' },
                    ]
                  : [
                      { label: 'Ca gãy Cafe (4h)', value: 46, color: '#0D9488', subLabel: 'Quán Cafe Q1' },
                      { label: 'Ca hành chính', value: 29, color: '#16A34A', subLabel: 'Văn phòng HQ' },
                      { label: 'Ca đêm (+30%)', value: 16, color: '#6366F1', subLabel: 'Xuyên qua 00:00' },
                      { label: 'Tăng ca OT', value: 9, color: '#D97706', subLabel: 'Đã được duyệt' },
                    ]
            }
          />
        </Card>
      </div>

      {error && <StateNotice kind="error" message={error} onRetry={() => loadData()} />}

      <div className="grid grid-cols-1 gap-6 xl:grid-cols-3">
        {/* Live Presence Table */}
        <Card
          className="xl:col-span-2"
          title={live?.currentShiftLabel || 'Trạng thái hiện diện nhân sự theo ca'}
          subtitle={lastUpdated ? `Cập nhật lần cuối lúc ${lastUpdated}` : 'Đang đồng bộ dữ liệu thực tế'}
          action={
            <button
              type="button"
              onClick={() => loadData()}
              disabled={loading}
              className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl border border-zinc-200 bg-white px-3 py-2 text-xs font-semibold text-zinc-700 transition-colors hover:bg-zinc-50 disabled:opacity-50"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} aria-hidden="true" />
              Làm mới
            </button>
          }
        >
          {/* Search + Status Filter Bar */}
          <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
            <div className="relative min-w-[220px] flex-1">
              <Search
                className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-zinc-400"
                aria-hidden="true"
              />
              <input
                type="search"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Tìm tên nhân viên hoặc chi nhánh..."
                aria-label="Tìm nhân sự trong ca"
                className="w-full rounded-xl border border-zinc-200 bg-zinc-50/70 py-2 pl-9 pr-3 text-sm text-zinc-950 placeholder:text-zinc-400 focus:border-teal-600 focus:bg-white"
              />
            </div>

            <div className="flex flex-wrap gap-1.5">
              {[
                { key: 'ALL', label: 'Tất cả' },
                { key: 'WARNING', label: 'Cảnh báo' },
                { key: 'IN_SHIFT', label: 'Trong ca' },
                { key: 'ON_BREAK', label: 'Nghỉ giữa ca' },
                { key: 'TEMP_OUT', label: 'Ra ngoài tạm' },
              ].map((tab) => {
                const active = statusFilter === tab.key;
                return (
                  <button
                    key={tab.key}
                    type="button"
                    onClick={() => setStatusFilter(tab.key)}
                    className={`cursor-pointer rounded-full px-3 py-1.5 text-xs font-semibold transition-colors ${
                      active
                        ? 'bg-zinc-950 text-white'
                        : 'bg-zinc-100 text-zinc-600 hover:bg-zinc-200/80'
                    }`}
                  >
                    {tab.label}
                  </button>
                );
              })}
            </div>
          </div>

          {loading ? (
            <StateNotice kind="loading" message="Đang tải danh sách nhân sự hiện diện..." />
          ) : filteredItems.length === 0 ? (
            <StateNotice
              kind="empty"
              message="Không có nhân sự nào khớp bộ lọc hiện tại. Thử chọn 'Tất cả' hoặc bấm Làm mới."
            />
          ) : (
            <div className="divide-y divide-zinc-100 overflow-hidden rounded-xl border border-zinc-200">
              {filteredItems.map((person, idx) => {
                const isWarn = normalizePresenceBucket(person.status) === 'WARNING';
                const dirMatch = directory.find((d) => d.fullName === person.fullName);
                return (
                  <div
                    key={`${person.branchId || 'branch'}-${person.fullName}-${person.detailLine}-${idx}`}
                    className={`flex flex-wrap items-center justify-between gap-3 px-4 py-3.5 ${
                      isWarn ? 'bg-red-50/50' : 'bg-white'
                    }`}
                  >
                    <div className="flex min-w-0 items-center gap-3">
                      <div
                        className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-xs font-bold ${
                          isWarn
                            ? 'bg-red-100 text-red-700'
                            : 'bg-teal-50 text-teal-700 ring-1 ring-inset ring-teal-200'
                        }`}
                      >
                        {person.initials}
                      </div>
                      <div className="min-w-0">
                        <p className="truncate text-sm font-semibold text-zinc-950">{person.fullName}</p>
                        <p className={`truncate text-xs ${isWarn ? 'font-medium text-red-700' : 'text-zinc-500'}`}>
                          {person.detailLine}
                        </p>
                      </div>
                    </div>

                    <div className="flex items-center gap-2.5">
                      <StatusBadge label={person.statusLabel} tone={badgeTone(person.status)} />
                      {dirMatch?.phoneNumber && (
                        <a
                          href={`tel:${dirMatch.phoneNumber}`}
                          aria-label={`Gọi cho ${person.fullName}`}
                          className="inline-flex h-8 w-8 items-center justify-center rounded-lg border border-zinc-200 bg-white text-zinc-600 transition-colors hover:border-teal-300 hover:bg-teal-50 hover:text-teal-700"
                        >
                          <Phone className="h-3.5 w-3.5" aria-hidden="true" />
                        </a>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </Card>

        {/* Right Column: Audit Log Timeline */}
        <Card
          title="Nhật ký kiểm toán & Cảnh báo"
          subtitle={`Lọc theo: ${scopeBranchLabel}`}
        >
          {scopedAuditEvents.length === 0 ? (
            <StateNotice kind="empty" message="Chưa có cảnh báo hoặc nhật ký kiểm toán nào ở chi nhánh này." />
          ) : (
            <ol className="space-y-4">
              {scopedAuditEvents.map((ev) => (
                <li
                  key={ev.id}
                  className="relative rounded-xl border border-zinc-200 bg-zinc-50/70 p-3.5"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-zinc-900">
                      {ev.tone === 'danger' && (
                        <ShieldAlert className="h-3.5 w-3.5 text-red-600" aria-hidden="true" />
                      )}
                      {ev.actor}
                    </span>
                    <span className="text-xs font-medium text-zinc-400 tabular-nums">{ev.time}</span>
                  </div>
                  <p className="mt-1.5 text-xs leading-relaxed text-zinc-600">{ev.action}</p>
                </li>
              ))}
            </ol>
          )}
        </Card>
      </div>
    </div>
  );
}
