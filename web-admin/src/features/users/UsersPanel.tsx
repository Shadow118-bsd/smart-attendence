'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { Lock, RefreshCw, Unlock, UserPlus } from 'lucide-react';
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
  const [defaultBranchId, setDefaultBranchId] = useState(branches[0]?.id || 'br-cafe-q1');

  const upperRole = userRole.toUpperCase();
  const isOrgOwnerOrAdmin = upperRole === 'OWNER' || upperRole === 'ADMIN';
  const canProvision = isOrgOwnerOrAdmin || upperRole === 'HR';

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
    }
  };

  return (
    <div className="space-y-6">
      <div className="rounded-xl border border-teal-200/80 bg-teal-50/70 px-4 py-3 text-xs font-medium text-teal-900">
        Khung demo module <code>identity_tenant</code> (Member 2 sẽ thay thế bằng lưu trữ PostgreSQL &amp; ghi vết{' '}
        <code>audit_logs</code> thật). <code>EMPLOYEE</code> tạo tại đây chỉ dùng trên Mobile App và tự động bị chặn khỏi Web Admin.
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
                ? 'OWNER / ADMIN có thể tạo Quản lý, HR, Kế toán, Nhân viên'
                : 'HR được tạo Quản lý chi nhánh, Kế toán và Nhân viên (không tự nâng lên OWNER/ADMIN)'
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
                    Vai trò (RBAC)
                  </label>
                  <select
                    id="u-role"
                    value={role}
                    onChange={(e) => setRole(e.target.value)}
                    className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                  >
                    <option value="EMPLOYEE">Nhân viên (Chỉ Mobile App)</option>
                    <option value="MANAGER">Quản lý chi nhánh (Web + Mobile)</option>
                    <option value="HR">Nhân sự HR (Web Admin)</option>
                    <option value="ACCOUNTANT">Kế toán (Web Admin)</option>
                    {isOrgOwnerOrAdmin && <option value="ADMIN">Quản trị viên (Web Admin)</option>}
                  </select>
                </div>

                <div>
                  <label htmlFor="u-branch" className="block text-xs font-semibold text-zinc-700">
                    Chi nhánh gán (ABAC)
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
                return (
                  <div
                    key={u.id}
                    className={`flex flex-wrap items-center justify-between gap-3 px-4 py-3.5 ${
                      u.active ? 'bg-white' : 'bg-zinc-50 opacity-70'
                    }`}
                  >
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
                          label={isEmployee ? 'Mobile App' : 'Web Admin + Mobile'}
                          tone={isEmployee ? 'neutral' : 'teal'}
                        />
                      </div>
                      <p className="mt-1 text-xs text-zinc-500">
                        {u.email} · {u.defaultBranchName} · {formatEmploymentLabel(u.employmentType)}
                      </p>
                    </div>

                    {canToggle && (
                      <button
                        type="button"
                        onClick={() => handleToggleActive(u)}
                        className="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-zinc-200 bg-white px-2.5 py-1.5 text-xs font-semibold text-zinc-700 hover:bg-zinc-50"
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
