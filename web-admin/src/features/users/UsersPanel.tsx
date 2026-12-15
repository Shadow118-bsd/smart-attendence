'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { KeyRound, Lock, Pencil, RefreshCw, Smartphone, Unlink, Unlock, UserCheck, UserPlus } from 'lucide-react';
import {
  BranchDto,
  BranchInviteDto,
  ManagedUserDto,
  MemberJoinLogDto,
  webAdminApi,
} from '../../shared/api/client';
import { Card, StateNotice, StatusBadge } from '../../shared/ui/Primitives';
import { formatEmploymentLabel, formatRoleLabel, formatVnd } from '../../shared/utils/uxCopy';

interface UsersPanelProps {
  token: string;
  userRole: string;
  branches: BranchDto[];
}

export function UsersPanel({ token, userRole, branches }: UsersPanelProps) {
  const [users, setUsers] = useState<ManagedUserDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('123456');
  const [role, setRole] = useState('EMPLOYEE');
  const [employmentType, setEmploymentType] = useState<'MONTHLY_FIXED' | 'HOURLY_SHIFT'>('HOURLY_SHIFT');
  const [defaultBranchId, setDefaultBranchId] = useState(branches[0]?.id || '');
  const [jobTitle, setJobTitle] = useState('');
  const [hourlyRate, setHourlyRate] = useState('');

  // Branch invites & join approvals
  const [invites, setInvites] = useState<BranchInviteDto[]>([]);
  const [joinRequests, setJoinRequests] = useState<MemberJoinLogDto[]>([]);
  const [inviteBranchId, setInviteBranchId] = useState(branches[0]?.id || '');
  const [inviteRequiresApproval, setInviteRequiresApproval] = useState(true);
  const [creatingInvite, setCreatingInvite] = useState(false);

  const [editingUserId, setEditingUserId] = useState<string | null>(null);
  const [editRole, setEditRole] = useState('EMPLOYEE');
  const [editEmpType, setEditEmpType] = useState<'MONTHLY_FIXED' | 'HOURLY_SHIFT'>('MONTHLY_FIXED');
  const [editBranchId, setEditBranchId] = useState('');
  const [busyUserId, setBusyUserId] = useState<string | null>(null);

  const upperRole = userRole.toUpperCase();
  const isOrgOwnerOrAdmin = upperRole === 'OWNER' || upperRole === 'ADMIN';
  const canProvision = isOrgOwnerOrAdmin || upperRole === 'HR';
  const canResetDevice = isOrgOwnerOrAdmin || upperRole === 'MANAGER';
  const canManageInvites = isOrgOwnerOrAdmin || upperRole === 'MANAGER';

  useEffect(() => {
    if (branches.length > 0 && !branches.some((b) => b.id === defaultBranchId)) {
      setDefaultBranchId(branches[0].id);
    }
    if (branches.length > 0 && !branches.some((b) => b.id === inviteBranchId)) {
      setInviteBranchId(branches[0].id);
    }
  }, [branches, defaultBranchId, inviteBranchId]);

  const loadUsers = useCallback(
    async (signal?: AbortSignal) => {
      setLoading(true);
      setError(null);
      try {
        const [list, invList, joinList] = await Promise.all([
          webAdminApi.getUsers(token, signal),
          canManageInvites ? webAdminApi.getBranchInvites(token, undefined, signal).catch(() => []) : Promise.resolve([]),
          canManageInvites ? webAdminApi.getJoinRequests(token, undefined, 'PENDING', signal).catch(() => []) : Promise.resolve([]),
        ]);
        setUsers(list);
        setInvites(invList);
        setJoinRequests(joinList);
      } catch (err) {
        if ((err as Error).name !== 'AbortError') {
          setError(err instanceof Error ? err.message : 'Không thể tải danh sách tài khoản.');
        }
      } finally {
        setLoading(false);
      }
    },
    [token, canManageInvites]
  );

  useEffect(() => {
    const controller = new AbortController();
    loadUsers(controller.signal);
    return () => controller.abort();
  }, [loadUsers]);

  const handleCreateUser = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!canProvision) return;
    setSaving(true);
    setError(null);
    setSuccess(null);
    try {
      const created = await webAdminApi.createUser(token, {
        fullName,
        email,
        password,
        role,
        employmentType,
        defaultBranchId,
        jobTitle: jobTitle.trim() || undefined,
        hourlyRate: hourlyRate ? Number(hourlyRate) : undefined,
      });
      setUsers((prev) => [created, ...prev]);
      setFullName('');
      setEmail('');
      setJobTitle('');
      setHourlyRate('');
      setSuccess(
        `Đã cấp tài khoản "${created.fullName}" (${formatRoleLabel(created.role)} · ${created.defaultBranchName}). Có thể đăng nhập ngay.`
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể tạo tài khoản mới.');
    } finally {
      setSaving(false);
    }
  };

  const handleToggleActive = async (target: ManagedUserDto) => {
    if (!canProvision) return;
    setBusyUserId(target.id);
    setError(null);
    setSuccess(null);
    try {
      const updated = await webAdminApi.updateUserAccess(token, target.id, {
        active: !target.active,
      });
      setUsers((prev) => prev.map((u) => (u.id === updated.id ? updated : u)));
      setSuccess(
        updated.active
          ? `Đã mở khóa tài khoản "${updated.fullName}".`
          : `Đã tạm khóa tài khoản "${updated.fullName}".`
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể cập nhật trạng thái tài khoản.');
    } finally {
      setBusyUserId(null);
    }
  };

  const handleSaveEditAccess = async (target: ManagedUserDto) => {
    if (!canProvision) return;
    setBusyUserId(target.id);
    setError(null);
    setSuccess(null);
    try {
      const updated = await webAdminApi.updateUserAccess(token, target.id, {
        role: editRole,
        employmentType: editEmpType,
        defaultBranchId: editBranchId || undefined,
      });
      setUsers((prev) => prev.map((u) => (u.id === updated.id ? updated : u)));
      setEditingUserId(null);
      setSuccess(`Đã cập nhật quyền và hợp đồng cho "${updated.fullName}".`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể cập nhật thông tin tài khoản.');
    } finally {
      setBusyUserId(null);
    }
  };

  const handleApproveDeviceReset = async (target: ManagedUserDto) => {
    if (!canResetDevice) return;
    setBusyUserId(target.id);
    setError(null);
    setSuccess(null);
    try {
      const res = await webAdminApi.approveDeviceReset(token, target.id);
      setSuccess(
        `Đã đặt lại liên kết thiết bị cho "${target.fullName}" (thu hồi ${res.revokedDevices} thiết bị, ${res.revokedSessions} phiên).`
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể đặt lại thiết bị lúc này.');
    } finally {
      setBusyUserId(null);
    }
  };

  const handleCreateInvite = async () => {
    if (!canManageInvites || !inviteBranchId) return;
    setCreatingInvite(true);
    setError(null);
    setSuccess(null);
    try {
      const inv = await webAdminApi.createBranchInvite(token, inviteBranchId, inviteRequiresApproval);
      setInvites((prev) => [inv, ...prev]);
      setSuccess(`Đã tạo mã mời ${inv.code} cho ${inv.branchName} (hiệu lực 60 phút).`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể tạo mã mời chi nhánh.');
    } finally {
      setCreatingInvite(false);
    }
  };

  const handleDecideJoin = async (req: MemberJoinLogDto, decision: 'APPROVE' | 'REJECT') => {
    setError(null);
    setSuccess(null);
    try {
      await webAdminApi.decideJoinRequest(token, req.id, {
        decision,
        hourlyRate: decision === 'APPROVE' ? 20000 : undefined,
        reason: decision === 'APPROVE' ? 'Đã duyệt gia nhập chi nhánh' : 'Từ chối yêu cầu',
      });
      setSuccess(
        decision === 'APPROVE'
          ? `Đã phê duyệt ${req.displayNameWithTitle} vào ${req.branchName}.`
          : `Đã từ chối yêu cầu của ${req.fullName}.`
      );
      await loadUsers();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể xử lý yêu cầu gia nhập.');
    }
  };

  const handleUnlinkBranch = async (target: ManagedUserDto) => {
    if (!canManageInvites) return;
    const reason = window.prompt(`Nhập lý do hủy liên kết chi nhánh cho "${target.fullName}":`, 'Điều chuyển chi nhánh');
    if (!reason || !reason.trim()) return;
    setBusyUserId(target.id);
    setError(null);
    setSuccess(null);
    try {
      await webAdminApi.unlinkBranchMember(token, target.id, { reason: reason.trim(), deactivateUser: false });
      setSuccess(`Đã hủy liên kết chi nhánh cho "${target.fullName}". Nhân viên có thể tham gia chi nhánh mới.`);
      await loadUsers();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể hủy liên kết chi nhánh.');
    } finally {
      setBusyUserId(null);
    }
  };

  return (
    <div className="space-y-6">
      <div className="rounded-xl border border-teal-200/80 bg-teal-50/70 px-4 py-3 text-xs font-medium text-teal-900">
        Mọi thay đổi cấp tài khoản, mã mời chi nhánh (hiệu lực 1 giờ), duyệt gia nhập và hủy liên kết đều được lưu vết kiểm toán tự động.
      </div>

      {success && <StateNotice kind="success" message={success} />}
      {error && <StateNotice kind="error" message={error} onRetry={() => loadUsers()} />}

      {canManageInvites && (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
          <Card
            className="lg:col-span-6"
            title="Mã mời chi nhánh (Hiệu lực 60 phút)"
            subtitle="Tạo mã mời để nhân viên tự đăng ký vào đúng chi nhánh và khóa 1 chi nhánh"
          >
            <div className="flex flex-wrap items-center gap-2.5">
              <select
                value={inviteBranchId}
                onChange={(e) => setInviteBranchId(e.target.value)}
                aria-label="Chọn chi nhánh tạo mã mời"
                className="rounded-xl border border-zinc-200 bg-zinc-50 px-3 py-2 text-xs font-semibold text-zinc-900"
              >
                {branches.map((b) => (
                  <option key={b.id} value={b.id}>
                    {b.name}
                  </option>
                ))}
              </select>
              <label className="flex items-center gap-1.5 text-xs text-zinc-700">
                <input
                  type="checkbox"
                  checked={inviteRequiresApproval}
                  onChange={(e) => setInviteRequiresApproval(e.target.checked)}
                />
                Cần duyệt
              </label>
              <button
                type="button"
                disabled={creatingInvite || !inviteBranchId}
                onClick={handleCreateInvite}
                className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl bg-teal-600 px-3.5 py-2 text-xs font-semibold text-white hover:bg-teal-700 disabled:opacity-50"
              >
                <KeyRound className="h-3.5 w-3.5" aria-hidden="true" />
                {creatingInvite ? 'Đang tạo...' : 'Tạo mã mời 1h'}
              </button>
            </div>
            {invites.length > 0 && (
              <div className="mt-3 space-y-2">
                {invites.slice(0, 4).map((inv) => (
                  <div
                    key={inv.id}
                    className="flex items-center justify-between rounded-xl border border-zinc-200 bg-zinc-50 px-3 py-2 text-xs"
                  >
                    <div>
                      <span className="font-mono text-sm font-bold text-teal-800">{inv.code}</span>
                      <span className="ml-2 text-zinc-600">{inv.branchName}</span>
                    </div>
                    <StatusBadge
                      label={inv.status === 'ACTIVE' ? 'Đang hoạt động' : inv.status === 'REVOKED' ? 'Đã thu hồi' : 'Hết hạn'}
                      tone={inv.status === 'ACTIVE' ? 'success' : 'neutral'}
                    />
                  </div>
                ))}
              </div>
            )}
          </Card>

          <Card
            className="lg:col-span-6"
            title={`Yêu cầu gia nhập chờ duyệt (${joinRequests.length})`}
            subtitle="Nhân viên đăng ký qua mã mời 1 giờ đang chờ phê duyệt vào quán"
          >
            {joinRequests.length === 0 ? (
              <p className="text-xs text-zinc-500">Hiện không có yêu cầu gia nhập nào đang chờ duyệt.</p>
            ) : (
              <div className="space-y-2.5">
                {joinRequests.map((jr) => (
                  <div
                    key={jr.id}
                    className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-zinc-200 bg-white p-3 text-xs"
                  >
                    <div>
                      <p className="font-semibold text-zinc-950">{jr.displayNameWithTitle}</p>
                      <p className="text-zinc-500">
                        {jr.email} · {jr.branchName} · Mã {jr.inviteCode}
                      </p>
                    </div>
                    <div className="flex gap-1.5">
                      <button
                        type="button"
                        onClick={() => handleDecideJoin(jr, 'APPROVE')}
                        className="inline-flex cursor-pointer items-center gap-1 rounded-lg bg-teal-600 px-2.5 py-1 text-xs font-semibold text-white hover:bg-teal-700"
                      >
                        <UserCheck className="h-3.5 w-3.5" aria-hidden="true" />
                        Duyệt
                      </button>
                      <button
                        type="button"
                        onClick={() => handleDecideJoin(jr, 'REJECT')}
                        className="cursor-pointer rounded-lg border border-red-200 bg-red-50 px-2.5 py-1 text-xs font-semibold text-red-700 hover:bg-red-100"
                      >
                        Từ chối
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </Card>
        </div>
      )}

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        {canProvision && (
          <Card
            className="lg:col-span-5"
            title="Cấp & Phân quyền Tài khoản"
            subtitle={
              isOrgOwnerOrAdmin
                ? 'Chủ hệ thống và Quản trị viên có thể tạo Quản lý, Nhân sự, Kế toán và Nhân viên'
                : 'Bộ phận Nhân sự có thể tạo Quản lý chi nhánh, Kế toán và Nhân viên'
            }
          >
            <form onSubmit={handleCreateUser} className="space-y-3.5">
              <div>
                <label htmlFor="u-fullname" className="block text-xs font-semibold text-zinc-700">
                  Họ và tên
                </label>
                <input
                  id="u-fullname"
                  type="text"
                  required
                  placeholder="Ví dụ: Nguyễn Minh Tâm"
                  value={fullName}
                  onChange={(e) => setFullName(e.target.value)}
                  className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                />
              </div>

              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <div>
                  <label htmlFor="u-email" className="block text-xs font-semibold text-zinc-700">
                    Email đăng nhập
                  </label>
                  <input
                    id="u-email"
                    type="email"
                    required
                    placeholder="tam@demo.vn"
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                  />
                </div>
                <div>
                  <label htmlFor="u-pass" className="block text-xs font-semibold text-zinc-700">
                    Mật khẩu khởi tạo
                  </label>
                  <input
                    id="u-pass"
                    type="text"
                    required
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                  />
                </div>
              </div>

              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <div>
                  <label htmlFor="u-role" className="block text-xs font-semibold text-zinc-700">
                    Vai trò truy cập
                  </label>
                  <select
                    id="u-role"
                    value={role}
                    onChange={(e) => setRole(e.target.value)}
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                  >
                    <option value="EMPLOYEE">Nhân viên (Chỉ ứng dụng di động)</option>
                    <option value="MANAGER">Quản lý chi nhánh (Cổng quản trị &amp; Di động)</option>
                    <option value="HR">Nhân sự (Cổng quản trị)</option>
                    <option value="ACCOUNTANT">Kế toán (Cổng quản trị)</option>
                    {isOrgOwnerOrAdmin && <option value="ADMIN">Quản trị viên (Cổng quản trị)</option>}
                  </select>
                </div>

                <div>
                  <label htmlFor="u-branch" className="block text-xs font-semibold text-zinc-700">
                    Chi nhánh phụ trách
                  </label>
                  <select
                    id="u-branch"
                    value={defaultBranchId}
                    onChange={(e) => setDefaultBranchId(e.target.value)}
                    disabled={role === 'ADMIN' || role === 'HR' || role === 'ACCOUNTANT'}
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white disabled:opacity-60"
                  >
                    {branches.map((b) => (
                      <option key={b.id} value={b.id}>
                        {b.name}
                      </option>
                    ))}
                  </select>
                </div>
              </div>

              <div>
                <label htmlFor="u-pay" className="block text-xs font-semibold text-zinc-700">
                  Hợp đồng tính lương (độc lập với chi nhánh)
                </label>
                <select
                  id="u-pay"
                  value={employmentType}
                  onChange={(e) =>
                    setEmploymentType(e.target.value as 'MONTHLY_FIXED' | 'HOURLY_SHIFT')
                  }
                  className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                >
                  <option value="MONTHLY_FIXED">Lương tháng cố định (Full-time)</option>
                  <option value="HOURLY_SHIFT">Lương theo giờ / ca (Part-time)</option>
                </select>
              </div>

              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <div>
                  <label htmlFor="u-jobtitle" className="block text-xs font-semibold text-zinc-700">
                    Chức danh (tùy chọn)
                  </label>
                  <input
                    id="u-jobtitle"
                    type="text"
                    placeholder="VD: Barista / Thu ngân"
                    value={jobTitle}
                    onChange={(e) => setJobTitle(e.target.value)}
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                  />
                </div>
                <div>
                  <label htmlFor="u-rate" className="block text-xs font-semibold text-zinc-700">
                    Lương giờ VNĐ/h (tùy chọn)
                  </label>
                  <input
                    id="u-rate"
                    type="number"
                    min={0}
                    placeholder="VD: 25000"
                    value={hourlyRate}
                    onChange={(e) => setHourlyRate(e.target.value)}
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                  />
                </div>
              </div>

              <button
                type="submit"
                disabled={saving}
                className="inline-flex w-full cursor-pointer items-center justify-center gap-2 rounded-xl bg-teal-600 px-4 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-teal-700 disabled:opacity-50"
              >
                <UserPlus className="h-4 w-4" aria-hidden="true" />
                {saving ? 'Đang tạo tài khoản...' : 'Tạo & Cấp quyền tài khoản'}
              </button>
            </form>
          </Card>
        )}

        <Card
          className={canProvision ? 'lg:col-span-7' : 'lg:col-span-12'}
          title={`Danh sách tài khoản hệ thống (${users.length})`}
          subtitle="Hiển thị rõ cổng truy cập được phép (Web Admin hay chỉ Mobile App) và phạm vi chi nhánh"
          action={
            <button
              type="button"
              onClick={() => loadUsers()}
              className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl border border-zinc-200 bg-white px-3 py-2 text-xs font-semibold text-zinc-700 hover:bg-zinc-50"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} aria-hidden="true" />
              Làm mới
            </button>
          }
        >
          {loading ? (
            <StateNotice kind="loading" message="Đang tải danh sách tài khoản..." />
          ) : (
            <div className="divide-y divide-zinc-100 overflow-hidden rounded-xl border border-zinc-200">
              {users.map((u) => {
                const isEmployee = u.role.toUpperCase() === 'EMPLOYEE';
                const canToggle =
                  canProvision && !(upperRole === 'HR' && ['OWNER', 'ADMIN'].includes(u.role.toUpperCase()));
                const isEditing = editingUserId === u.id;
                const isBusy = busyUserId === u.id;
                return (
                  <div
                    key={u.id}
                    className={`space-y-3 px-4 py-3.5 ${
                      u.active ? 'bg-white' : 'bg-zinc-50 opacity-75'
                    }`}
                  >
                    <div className="flex flex-wrap items-center justify-between gap-3">
                      <div className="min-w-0">
                        <div className="flex flex-wrap items-center gap-2">
                          <p className="text-sm font-semibold text-zinc-950">
                            {u.displayNameWithTitle || u.fullName}{' '}
                            <span className="text-xs font-normal text-zinc-500">({u.employeeCode})</span>
                          </p>
                          <StatusBadge
                            label={formatRoleLabel(u.role)}
                            tone={u.role === 'OWNER' || u.role === 'ADMIN' ? 'teal' : isEmployee ? 'neutral' : 'success'}
                          />
                          {u.hourlyRate ? (
                            <StatusBadge label={`${formatVnd(u.hourlyRate)}/h`} tone="teal" />
                          ) : null}
                          {u.branchLocked ? <StatusBadge label="Khóa 1 chi nhánh" tone="warning" /> : null}
                        </div>
                        <p className="mt-1 text-xs text-zinc-500">
                          {u.email} · {u.defaultBranchName || 'Chưa gắn chi nhánh'} · {formatEmploymentLabel(u.employmentType)}
                        </p>
                      </div>

                      <div className="flex flex-wrap items-center gap-2">
                        {canManageInvites && u.defaultBranchId && u.role !== 'OWNER' && (
                          <button
                            type="button"
                            disabled={isBusy}
                            onClick={() => handleUnlinkBranch(u)}
                            className="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-zinc-200 bg-white px-2.5 py-1.5 text-xs font-semibold text-zinc-700 hover:bg-zinc-50 disabled:opacity-50"
                          >
                            <Unlink className="h-3.5 w-3.5 text-amber-600" aria-hidden="true" />
                            Hủy chi nhánh
                          </button>
                        )}
                        {canResetDevice && (
                          <button
                            type="button"
                            disabled={isBusy}
                            onClick={() => handleApproveDeviceReset(u)}
                            className="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-zinc-200 bg-white px-2.5 py-1.5 text-xs font-semibold text-zinc-700 hover:bg-zinc-50 disabled:opacity-50"
                          >
                            <Smartphone className="h-3.5 w-3.5 text-teal-600" aria-hidden="true" />
                            Đặt lại thiết bị
                          </button>
                        )}
                        {canToggle && (
                          <>
                            <button
                              type="button"
                              disabled={isBusy}
                              onClick={() => {
                                if (isEditing) {
                                  setEditingUserId(null);
                                } else {
                                  setEditingUserId(u.id);
                                  setEditRole(u.role);
                                  setEditEmpType(
                                    u.employmentType === 'HOURLY_SHIFT' ? 'HOURLY_SHIFT' : 'MONTHLY_FIXED'
                                  );
                                  setEditBranchId(u.defaultBranchId || branches[0]?.id || '');
                                }
                              }}
                              className="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-zinc-200 bg-white px-2.5 py-1.5 text-xs font-semibold text-zinc-700 hover:bg-zinc-50 disabled:opacity-50"
                            >
                              <Pencil className="h-3.5 w-3.5 text-zinc-600" aria-hidden="true" />
                              {isEditing ? 'Hủy sửa' : 'Sửa quyền'}
                            </button>
                            <button
                              type="button"
                              disabled={isBusy}
                              onClick={() => handleToggleActive(u)}
                              className="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-zinc-200 bg-white px-2.5 py-1.5 text-xs font-semibold text-zinc-700 hover:bg-zinc-50 disabled:opacity-50"
                            >
                              {u.active ? (
                                <>
                                  <Lock className="h-3.5 w-3.5 text-amber-600" aria-hidden="true" />
                                  Tạm khóa
                                </>
                              ) : (
                                <>
                                  <Unlock className="h-3.5 w-3.5 text-teal-600" aria-hidden="true" />
                                  Mở khóa
                                </>
                              )}
                            </button>
                          </>
                        )}
                      </div>
                    </div>

                    {isEditing && canToggle && (
                      <div className="grid grid-cols-1 gap-2 rounded-xl border border-teal-200 bg-teal-50/40 p-3 sm:grid-cols-4">
                        <select
                          value={editRole}
                          onChange={(e) => setEditRole(e.target.value)}
                          aria-label="Sửa vai trò"
                          className="rounded-lg border border-zinc-200 bg-white px-2.5 py-1.5 text-xs"
                        >
                          <option value="EMPLOYEE">Nhân viên</option>
                          <option value="MANAGER">Quản lý chi nhánh</option>
                          <option value="HR">Nhân sự</option>
                          <option value="ACCOUNTANT">Kế toán</option>
                          {isOrgOwnerOrAdmin && <option value="ADMIN">Quản trị viên</option>}
                          {u.role === 'OWNER' && <option value="OWNER">Chủ hệ thống</option>}
                        </select>
                        <select
                          value={editBranchId}
                          onChange={(e) => setEditBranchId(e.target.value)}
                          aria-label="Sửa chi nhánh"
                          className="rounded-lg border border-zinc-200 bg-white px-2.5 py-1.5 text-xs"
                        >
                          {branches.map((b) => (
                            <option key={b.id} value={b.id}>
                              {b.name}
                            </option>
                          ))}
                        </select>
                        <select
                          value={editEmpType}
                          onChange={(e) =>
                            setEditEmpType(e.target.value as 'MONTHLY_FIXED' | 'HOURLY_SHIFT')
                          }
                          aria-label="Sửa hợp đồng lương"
                          className="rounded-lg border border-zinc-200 bg-white px-2.5 py-1.5 text-xs"
                        >
                          <option value="MONTHLY_FIXED">Lương tháng cố định</option>
                          <option value="HOURLY_SHIFT">Lương theo giờ / ca</option>
                        </select>
                        <button
                          type="button"
                          disabled={isBusy}
                          onClick={() => handleSaveEditAccess(u)}
                          className="cursor-pointer rounded-lg bg-teal-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-teal-700 disabled:opacity-50"
                        >
                          Lưu thay đổi
                        </button>
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}
