'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { Lock, Pencil, RefreshCw, Smartphone, Unlock, UserPlus } from 'lucide-react';
import { BranchDto, ManagedUserDto, webAdminApi } from '../../shared/api/client';
import { Card, StateNotice, StatusBadge } from '../../shared/ui/Primitives';
import { formatEmploymentLabel, formatRoleLabel } from '../../shared/utils/uxCopy';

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
  const [employmentType, setEmploymentType] = useState<'MONTHLY_FIXED' | 'HOURLY_SHIFT'>('MONTHLY_FIXED');
  const [defaultBranchId, setDefaultBranchId] = useState(branches[0]?.id || '');

  const [editingUserId, setEditingUserId] = useState<string | null>(null);
  const [editRole, setEditRole] = useState('EMPLOYEE');
  const [editEmpType, setEditEmpType] = useState<'MONTHLY_FIXED' | 'HOURLY_SHIFT'>('MONTHLY_FIXED');
  const [editBranchId, setEditBranchId] = useState('');
  const [busyUserId, setBusyUserId] = useState<string | null>(null);

  const upperRole = userRole.toUpperCase();
  const isOrgOwnerOrAdmin = upperRole === 'OWNER' || upperRole === 'ADMIN';
  const canProvision = isOrgOwnerOrAdmin || upperRole === 'HR';
  const canResetDevice = isOrgOwnerOrAdmin || upperRole === 'MANAGER';

  useEffect(() => {
    if (branches.length > 0 && !branches.some((b) => b.id === defaultBranchId)) {
      setDefaultBranchId(branches[0].id);
    }
  }, [branches, defaultBranchId]);

  const loadUsers = useCallback(
    async (signal?: AbortSignal) => {
      setLoading(true);
      setError(null);
      try {
        const list = await webAdminApi.getUsers(token, signal);
        setUsers(list);
      } catch (err) {
        if ((err as Error).name !== 'AbortError') {
          setError(err instanceof Error ? err.message : 'Không thể tải danh sách tài khoản.');
        }
      } finally {
        setLoading(false);
      }
    },
    [token]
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
      });
      setUsers((prev) => [created, ...prev]);
      setFullName('');
      setEmail('');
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

  return (
    <div className="space-y-6">
      <div className="rounded-xl border border-teal-200/80 bg-teal-50/70 px-4 py-3 text-xs font-medium text-teal-900">
        Mọi thay đổi cấp tài khoản và phân quyền đều được lưu vết kiểm toán tự động. Tài khoản Nhân viên chỉ sử dụng
        trên ứng dụng di động và được bảo vệ tách biệt khỏi cổng quản trị.
      </div>

      {success && <StateNotice kind="success" message={success} />}
      {error && <StateNotice kind="error" message={error} onRetry={() => loadUsers()} />}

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
                            {u.fullName}{' '}
                            <span className="text-xs font-normal text-zinc-500">({u.employeeCode})</span>
                          </p>
                          <StatusBadge
                            label={formatRoleLabel(u.role)}
                            tone={u.role === 'OWNER' || u.role === 'ADMIN' ? 'teal' : isEmployee ? 'neutral' : 'success'}
                          />
                          <StatusBadge
                            label={isEmployee ? 'Ứng dụng di động' : 'Quản trị & Di động'}
                            tone={isEmployee ? 'neutral' : 'teal'}
                          />
                        </div>
                        <p className="mt-1 text-xs text-zinc-500">
                          {u.email} · {u.defaultBranchName || 'Toàn hệ thống'} · {formatEmploymentLabel(u.employmentType)}
                        </p>
                      </div>

                      <div className="flex flex-wrap items-center gap-2">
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
