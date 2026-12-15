'use client';

import React, { useState } from 'react';
import {
  Activity,
  Building2,
  CalendarDays,
  CheckSquare,
  ChevronRight,
  LogOut,
  MapPin,
  Menu,
  PanelLeftClose,
  PanelLeftOpen,
  ShieldCheck,
  TrendingUp,
  Users,
  Wallet,
  Wifi,
  X,
} from 'lucide-react';
import { ApprovalsPanel } from '../features/approvals/ApprovalsPanel';
import { AuditPresencePanel } from '../features/audit/AuditPresencePanel';
import { BranchesPanel } from '../features/onboarding/BranchesPanel';
import { PayrollPanel } from '../features/payroll/PayrollPanel';
import { RevenuePanel } from '../features/revenue/RevenuePanel';
import { RosterPanel } from '../features/roster/RosterPanel';
import { UsersPanel } from '../features/users/UsersPanel';
import { BranchDto, LoginData, OrgType, UserDto, webAdminApi } from '../shared/api/client';
import { StateNotice, StatusBadge } from '../shared/ui/Primitives';
import { formatOrgTypeLabel, formatRoleLabel } from '../shared/utils/uxCopy';

type TabKey = 'audit' | 'roster' | 'approvals' | 'revenue' | 'payroll' | 'users' | 'branches';

interface NavItem {
  key: TabKey;
  label: string;
  description: string;
  icon: React.ComponentType<{ className?: string }>;
}

const NAV_ITEMS: NavItem[] = [
  {
    key: 'audit',
    label: 'Tổng quan & Hiện diện',
    description: 'Giám sát nhân sự theo ca và nhật ký kiểm toán',
    icon: Activity,
  },
  {
    key: 'roster',
    label: 'Lịch phân ca tuần',
    description: 'Xếp ca hành chính, ca gãy 4h–6h và ca đêm qua 00:00',
    icon: CalendarDays,
  },
  {
    key: 'approvals',
    label: 'Phê duyệt đơn từ',
    description: 'Duyệt nghỉ phép, tăng ca, đổi ca và giải trình kèm ảnh',
    icon: CheckSquare,
  },
  {
    key: 'revenue',
    label: 'Doanh thu & Labor Cost',
    description: 'Chốt doanh thu ngày, duyệt sửa kèm lý do & đối soát sửa công thủ công',
    icon: TrendingUp,
  },
  {
    key: 'payroll',
    label: 'Bảng công & Lương',
    description: 'Chốt kỳ lương tháng (Full-time) và lương giờ/ca (Part-time)',
    icon: Wallet,
  },
  {
    key: 'users',
    label: 'Nhân sự & Tài khoản',
    description: 'Cấp tài khoản Web Admin / Mobile, phân quyền và gán chi nhánh',
    icon: Users,
  },
  {
    key: 'branches',
    label: 'Chi nhánh & Wi-Fi',
    description: 'Cấu hình mô hình tổ chức, vị trí GPS và Wi-Fi từng chi nhánh',
    icon: Building2,
  },
];

class PanelErrorBoundary extends React.Component<
  { children: React.ReactNode },
  { hasError: boolean }
> {
  constructor(props: { children: React.ReactNode }) {
    super(props);
    this.state = { hasError: false };
  }
  static getDerivedStateFromError() {
    return { hasError: true };
  }
  render() {
    if (this.state.hasError) {
      return (
        <StateNotice
          kind="error"
          message="Đã xảy ra lỗi hiển thị ở mục này. Vui lòng thử tải lại."
          onRetry={() => this.setState({ hasError: false })}
        />
      );
    }
    return this.props.children;
  }
}

function getInitials(name: string): string {
  const parts = name.trim().split(/\s+/);
  if (parts.length <= 1) return (parts[0] || 'QL').slice(0, 2).toUpperCase();
  return `${parts[parts.length - 2][0]}${parts[parts.length - 1][0]}`.toUpperCase();
}

const WEB_ADMIN_ALLOWED_ROLES = new Set([
  'OWNER',
  'ADMIN',
  'HR',
  'ACCOUNTANT',
  'MANAGER',
]);

export default function WebAdminPage() {
  const [token, setToken] = useState<string | null>(null);
  const [refreshToken, setRefreshToken] = useState<string | null>(null);
  const [user, setUser] = useState<UserDto | null>(null);
  const [branches, setBranches] = useState<BranchDto[]>([]);
  const [orgType, setOrgType] = useState<OrgType>('HYBRID');
  const [selectedBranchId, setSelectedBranchId] = useState<string>('ALL');
  const [activeTab, setActiveTab] = useState<TabKey>('audit');
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);

  const [authScreen, setAuthScreen] = useState<'LOGIN' | 'ONBOARDING'>('LOGIN');
  const [email, setEmail] = useState('owner@demo.vn');
  const [password, setPassword] = useState('123456');
  const [obOrgName, setObOrgName] = useState('Chuỗi Cafe Sài Gòn');
  const [obOrgType, setObOrgType] = useState<OrgType>('CAFE');
  const [obBranchName, setObBranchName] = useState('Chi nhánh Quận 1');
  const [obOwnerName, setObOwnerName] = useState('Nguyễn Chủ Doanh Nghiệp');
  const [obOwnerEmail, setObOwnerEmail] = useState('founder@demo.vn');
  const [obOwnerPassword, setObOwnerPassword] = useState('123456');
  const [obSeedDemo, setObSeedDemo] = useState(true);

  const [loggingIn, setLoggingIn] = useState(false);
  const [loginError, setLoginError] = useState<string | null>(null);

  const applyAuthenticatedSession = (data: LoginData) => {
    setToken(data.accessToken);
    setRefreshToken(data.refreshToken);
    setUser(data.user);
    setBranches(data.assignedBranches);
    setOrgType(data.orgType || 'HYBRID');
    setSelectedBranchId(data.assignedBranches.length === 1 ? data.assignedBranches[0].id : 'ALL');
    setActiveTab('audit');
  };

  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoggingIn(true);
    setLoginError(null);
    try {
      const data = await webAdminApi.login(email, password);
      if (!WEB_ADMIN_ALLOWED_ROLES.has((data.user?.role || '').toUpperCase())) {
        setLoginError(
          'Tài khoản Nhân viên chỉ sử dụng trên ứng dụng di động Mobile App. Vui lòng đăng nhập bằng Chủ hệ thống, Quản lý hoặc HR.'
        );
        return;
      }
      applyAuthenticatedSession(data);
    } catch (err) {
      setLoginError(err instanceof Error ? err.message : 'Không thể đăng nhập lúc này.');
    } finally {
      setLoggingIn(false);
    }
  };

  const handleOnboarding = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoggingIn(true);
    setLoginError(null);
    try {
      const data = await webAdminApi.onboardOrganization({
        organizationName: obOrgName,
        orgType: obOrgType,
        branchName: obBranchName,
        ownerName: obOwnerName,
        ownerEmail: obOwnerEmail,
        ownerPassword: obOwnerPassword,
        seedDemoData: obOrgType === 'CAFE' ? obSeedDemo : false,
        closingTime: obOrgType === 'CAFE' ? '22:00' : undefined,
      });
      applyAuthenticatedSession(data);
    } catch (err) {
      setLoginError(err instanceof Error ? err.message : 'Không thể khởi tạo tổ chức lúc này.');
    } finally {
      setLoggingIn(false);
    }
  };

  const handleBranchUpdated = (updated: BranchDto) => {
    setBranches((prev) => prev.map((b) => (b.id === updated.id ? updated : b)));
  };

  const handleBranchCreated = (created: BranchDto) => {
    setBranches((prev) => [...prev, created]);
  };

  const handleLogout = async () => {
    if (token) {
      await webAdminApi.logout(token, refreshToken).catch(() => {});
    }
    setToken(null);
    setRefreshToken(null);
    setUser(null);
    setBranches([]);
    setAuthScreen('LOGIN');
    setLoginError(null);
    setMobileMenuOpen(false);
  };

  if (!token || !user) {
    return (
      <main className="min-h-screen bg-[#FAFAFA] lg:grid lg:grid-cols-12">
        {/* Left Brand Panel */}
        <div className="hidden flex-col justify-between bg-zinc-950 p-10 text-white lg:col-span-5 lg:flex xl:p-14">
          <div>
            <div className="flex items-center gap-3">
              <div className="flex h-11 w-11 items-center justify-center rounded-2xl bg-teal-600 text-white">
                <ShieldCheck className="h-6 w-6" aria-hidden="true" />
              </div>
              <div>
                <p className="font-display text-lg font-bold tracking-tight">SmartAttendance</p>
                <p className="text-xs text-zinc-400">Cổng Quản Trị Nhân Sự &amp; Vận Hành</p>
              </div>
            </div>

            <h1 className="mt-12 font-display text-3xl font-bold leading-tight tracking-tight text-white">
              Quản lý chấm công 3 yếu tố cho Doanh nghiệp và Quán Cafe.
            </h1>
            <p className="mt-4 max-w-md text-sm leading-relaxed text-zinc-400">
              Đồng bộ thời gian thực với ứng dụng di động nhân viên: giám sát hiện diện theo ca,
              xếp lịch ca gãy/ca đêm, phê duyệt giải trình và chốt bảng lương hai chế độ.
            </p>

            <div className="mt-10 space-y-4">
              <div className="flex items-start gap-3 rounded-2xl border border-zinc-800 bg-zinc-900/70 p-4">
                <Wifi className="mt-0.5 h-5 w-5 shrink-0 text-teal-400" aria-hidden="true" />
                <div>
                  <p className="text-sm font-semibold text-white">Khóa vị trí GPS &amp; Wi-Fi BSSID đa chi nhánh</p>
                  <p className="mt-0.5 text-xs text-zinc-400">
                    Cấu hình bán kính 100m–1000m và đồng bộ tức thì xuống máy nhân viên.
                  </p>
                </div>
              </div>
              <div className="flex items-start gap-3 rounded-2xl border border-zinc-800 bg-zinc-900/70 p-4">
                <Wallet className="mt-0.5 h-5 w-5 shrink-0 text-teal-400" aria-hidden="true" />
                <div>
                  <p className="text-sm font-semibold text-white">Tính lương song song Văn phòng &amp; Part-time</p>
                  <p className="mt-0.5 text-xs text-zinc-400">
                    Tự động cộng phụ cấp ca đêm +30%, tăng ca OT và khấu trừ đi muộn.
                  </p>
                </div>
              </div>
            </div>
          </div>

          <p className="text-xs text-zinc-500">
            SmartAttendance v2 · Hệ thống quản trị chấm công và vận hành tập trung
          </p>
        </div>

        {/* Right Login Form */}
        <div className="flex min-h-screen items-center justify-center p-6 sm:p-10 lg:col-span-7">
          <div className="w-full max-w-md">
            <div className="mb-8 flex items-center gap-3 lg:hidden">
              <div className="flex h-11 w-11 items-center justify-center rounded-2xl bg-teal-600 text-white">
                <ShieldCheck className="h-6 w-6" aria-hidden="true" />
              </div>
              <div>
                <p className="font-display text-lg font-bold text-zinc-950">SmartAttendance</p>
                <p className="text-xs text-zinc-500">Cổng Quản Trị Nhân Sự</p>
              </div>
            </div>

            <div className="rounded-2xl border border-zinc-200 bg-white p-6 sm:p-8">
              <div className="mb-5 grid grid-cols-2 rounded-xl bg-zinc-100 p-1">
                <button
                  type="button"
                  onClick={() => {
                    setAuthScreen('LOGIN');
                    setLoginError(null);
                  }}
                  className={`cursor-pointer rounded-lg py-2 text-xs font-semibold transition-colors ${
                    authScreen === 'LOGIN' ? 'bg-white text-zinc-950 shadow-sm' : 'text-zinc-600'
                  }`}
                >
                  Đăng nhập quản trị
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setAuthScreen('ONBOARDING');
                    setLoginError(null);
                  }}
                  className={`cursor-pointer rounded-lg py-2 text-xs font-semibold transition-colors ${
                    authScreen === 'ONBOARDING' ? 'bg-white text-zinc-950 shadow-sm' : 'text-zinc-600'
                  }`}
                >
                  Khởi tạo Tổ chức mới
                </button>
              </div>

              {authScreen === 'LOGIN' ? (
                <>
                  <h2 className="font-display text-2xl font-bold tracking-tight text-zinc-950">
                    Đăng nhập quản trị
                  </h2>
                  <p className="mt-1.5 text-sm text-zinc-500">
                    Dành cho Chủ hệ thống, Nhân sự, Kế toán và Quản lý chi nhánh.
                  </p>

                  <form onSubmit={handleLogin} className="mt-6 space-y-4">
                    {loginError && <StateNotice kind="error" message={loginError} />}

                    <div>
                      <label htmlFor="admin-email" className="block text-xs font-semibold text-zinc-700">
                        Email tài khoản quản trị
                      </label>
                      <input
                        id="admin-email"
                        name="email"
                        type="email"
                        autoComplete="username"
                        required
                        value={email}
                        onChange={(e) => setEmail(e.target.value)}
                        placeholder="owner@demo.vn"
                        className="mt-1.5 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2.5 text-sm text-zinc-950 placeholder:text-zinc-400 focus:border-teal-600 focus:bg-white"
                      />
                    </div>

                    <div>
                      <label htmlFor="admin-password" className="block text-xs font-semibold text-zinc-700">
                        Mật khẩu
                      </label>
                      <input
                        id="admin-password"
                        name="password"
                        type="password"
                        autoComplete="current-password"
                        required
                        value={password}
                        onChange={(e) => setPassword(e.target.value)}
                        className="mt-1.5 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2.5 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                      />
                    </div>

                    <button
                      type="submit"
                      disabled={loggingIn}
                      className="mt-2 inline-flex w-full cursor-pointer items-center justify-center gap-2 rounded-xl bg-teal-600 px-4 py-3 text-sm font-semibold text-white transition-colors hover:bg-teal-700 disabled:cursor-not-allowed disabled:opacity-60"
                    >
                      {loggingIn ? 'Đang xác thực...' : 'Đăng nhập hệ thống'}
                      <ChevronRight className="h-4 w-4" aria-hidden="true" />
                    </button>
                  </form>

                  <div className="mt-6 rounded-xl border border-teal-200/70 bg-teal-50/60 p-3.5">
                    <p className="text-xs font-semibold text-teal-900">Tài khoản dùng thử theo vai trò &amp; chi nhánh</p>
                    <div className="mt-2 flex flex-wrap gap-2">
                      <button
                        type="button"
                        onClick={() => {
                          setEmail('owner@demo.vn');
                          setPassword('123456');
                        }}
                        className="cursor-pointer rounded-lg border border-teal-200 bg-white px-2.5 py-1 text-xs font-medium text-teal-800 hover:bg-teal-50"
                      >
                        Chủ hệ thống: owner@demo.vn
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          setEmail('hr@demo.vn');
                          setPassword('123456');
                        }}
                        className="cursor-pointer rounded-lg border border-zinc-200 bg-white px-2.5 py-1 text-xs font-medium text-zinc-700 hover:bg-zinc-50"
                      >
                        Nhân sự: hr@demo.vn
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          setEmail('manager@demo.vn');
                          setPassword('123456');
                        }}
                        className="cursor-pointer rounded-lg border border-zinc-200 bg-white px-2.5 py-1 text-xs font-medium text-zinc-700 hover:bg-zinc-50"
                      >
                        Quản lý Cafe Q1: manager@demo.vn
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          setEmail('manager_office@demo.vn');
                          setPassword('123456');
                        }}
                        className="cursor-pointer rounded-lg border border-zinc-200 bg-white px-2.5 py-1 text-xs font-medium text-zinc-700 hover:bg-zinc-50"
                      >
                        Quản lý VP HQ: manager_office@demo.vn
                      </button>
                    </div>
                    <p className="mt-2.5 text-[11px] leading-relaxed text-zinc-500">
                      Tài khoản nhân viên chỉ sử dụng trên ứng dụng di động và không được truy cập cổng quản trị.
                    </p>
                  </div>
                </>
              ) : (
                <>
                  <h2 className="font-display text-2xl font-bold tracking-tight text-zinc-950">
                    Khởi tạo Tổ chức mới
                  </h2>
                  <p className="mt-1.5 text-sm text-zinc-500">
                    Tạo tài khoản Chủ hệ thống đầu tiên, chọn mô hình vận hành và chi nhánh khởi đầu.
                  </p>

                  <form onSubmit={handleOnboarding} className="mt-5 space-y-3.5">
                    {loginError && <StateNotice kind="error" message={loginError} />}

                    <div>
                      <label htmlFor="ob-org-name" className="block text-xs font-semibold text-zinc-700">
                        Tên Doanh nghiệp / Quán
                      </label>
                      <input
                        id="ob-org-name"
                        type="text"
                        required
                        value={obOrgName}
                        onChange={(e) => setObOrgName(e.target.value)}
                        className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                      />
                    </div>

                    <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                      <div>
                        <label htmlFor="ob-org-type" className="block text-xs font-semibold text-zinc-700">
                          Mô hình vận hành
                        </label>
                        <select
                          id="ob-org-type"
                          value={obOrgType}
                          onChange={(e) => setObOrgType(e.target.value as OrgType)}
                          className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                        >
                          <option value="HYBRID">Kết hợp (VP &amp; Cafe)</option>
                          <option value="OFFICE">Doanh nghiệp Văn phòng</option>
                          <option value="CAFE">Quán Cafe / Chuỗi F&amp;B</option>
                        </select>
                      </div>
                      <div>
                        <label htmlFor="ob-branch-name" className="block text-xs font-semibold text-zinc-700">
                          Chi nhánh đầu tiên
                        </label>
                        <input
                          id="ob-branch-name"
                          type="text"
                          required
                          value={obBranchName}
                          onChange={(e) => setObBranchName(e.target.value)}
                          className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                        />
                      </div>
                    </div>

                    <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                      <div>
                        <label htmlFor="ob-owner-name" className="block text-xs font-semibold text-zinc-700">
                          Họ tên Chủ hệ thống
                        </label>
                        <input
                          id="ob-owner-name"
                          type="text"
                          required
                          value={obOwnerName}
                          onChange={(e) => setObOwnerName(e.target.value)}
                          className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                        />
                      </div>
                      <div>
                        <label htmlFor="ob-owner-email" className="block text-xs font-semibold text-zinc-700">
                          Email Chủ hệ thống
                        </label>
                        <input
                          id="ob-owner-email"
                          type="email"
                          required
                          value={obOwnerEmail}
                          onChange={(e) => setObOwnerEmail(e.target.value)}
                          className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                        />
                      </div>
                    </div>

                    <div>
                      <label htmlFor="ob-owner-pass" className="block text-xs font-semibold text-zinc-700">
                        Mật khẩu (tối thiểu 6 ký tự)
                      </label>
                      <input
                        id="ob-owner-pass"
                        type="password"
                        required
                        value={obOwnerPassword}
                        onChange={(e) => setObOwnerPassword(e.target.value)}
                        className="mt-1 block w-full rounded-xl border border-zinc-200 bg-zinc-50/70 px-3.5 py-2 text-sm text-zinc-950 focus:border-teal-600 focus:bg-white"
                      />
                    </div>

                    {obOrgType === 'CAFE' && (
                      <label className="flex items-center gap-2 rounded-xl border border-teal-200 bg-teal-50/70 px-3 py-2 text-xs font-medium text-teal-900">
                        <input
                          type="checkbox"
                          checked={obSeedDemo}
                          onChange={(e) => setObSeedDemo(e.target.checked)}
                          className="h-4 w-4 rounded border-teal-300 text-teal-600"
                        />
                        Tạo sẵn dữ liệu mẫu Chuỗi Cafe (2 chi nhánh, 5 ca F&amp;B &amp; nhân sự mẫu)
                      </label>
                    )}

                    <button
                      type="submit"
                      disabled={loggingIn}
                      className="inline-flex w-full cursor-pointer items-center justify-center gap-2 rounded-xl bg-teal-600 px-4 py-3 text-sm font-semibold text-white transition-colors hover:bg-teal-700 disabled:opacity-60"
                    >
                      {loggingIn ? 'Đang khởi tạo...' : 'Tạo Tổ chức & Vào Web Admin'}
                      <ChevronRight className="h-4 w-4" aria-hidden="true" />
                    </button>
                  </form>
                </>
              )}
            </div>
          </div>
        </div>
      </main>
    );
  }

  const upperRole = user.role.toUpperCase();
  const canViewUsers = ['OWNER', 'ADMIN', 'HR', 'MANAGER', 'ACCOUNTANT'].includes(upperRole);
  const canViewRevenue = ['OWNER', 'ADMIN', 'ACCOUNTANT'].includes(upperRole);
  const isAccountant = upperRole === 'ACCOUNTANT';
  const visibleNavItems = NAV_ITEMS.filter(
    (item) => (item.key !== 'users' || canViewUsers) && (item.key !== 'revenue' || canViewRevenue)
  ).map((item) => {
    if (item.key === 'revenue' && isAccountant) {
      return {
        ...item,
        label: 'Chi tiết & Sổ doanh thu',
        description: 'Biểu đồ doanh thu theo ngày/tuần/quý, nhập & chốt khóa doanh thu',
      };
    }
    if (item.key === 'payroll' && isAccountant) {
      return {
        ...item,
        label: 'Làm lương nhân viên',
        description: 'Thiết lập mức lương, kiểm tra trước và chốt khóa sổ kỳ lương',
      };
    }
    return item;
  });
  const currentNav = visibleNavItems.find((item) => item.key === activeTab) || visibleNavItems[0];
  const singleBranch = branches.length === 1 ? branches[0] : null;

  return (
    <div className="min-h-screen bg-[#FAFAFA] lg:flex">
      {/* Mobile Sidebar Backdrop */}
      {mobileMenuOpen && (
        <div
          className="fixed inset-0 z-40 bg-zinc-950/40 backdrop-blur-[1px] lg:hidden"
          onClick={() => setMobileMenuOpen(false)}
          aria-hidden="true"
        />
      )}

      {/* Left Sidebar (Collapsible Icon-Rail from 21st.dev @isaiahbjork/app-dashboard-shell) */}
      <aside
        className={`fixed inset-y-0 left-0 z-50 flex flex-col border-r border-zinc-200 bg-white transition-all duration-200 lg:static lg:translate-x-0 ${
          sidebarCollapsed ? 'lg:w-20' : 'w-64'
        } ${mobileMenuOpen ? 'translate-x-0' : '-translate-x-full'}`}
      >
        <div className="flex h-16 items-center justify-between border-b border-zinc-200 px-4">
          <div className="flex items-center gap-2.5 overflow-hidden">
            <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-teal-600 text-white">
              <ShieldCheck className="h-5 w-5" aria-hidden="true" />
            </div>
            {!sidebarCollapsed && (
              <div className="min-w-0">
                <p className="truncate font-display text-sm font-bold tracking-tight text-zinc-950">
                  SmartAttendance
                </p>
                <p className="truncate text-[11px] font-medium text-zinc-500">Cổng Quản Trị v2</p>
              </div>
            )}
          </div>
          <button
            type="button"
            onClick={() => setSidebarCollapsed((v) => !v)}
            aria-label={sidebarCollapsed ? 'Mở rộng thanh bên' : 'Thu gọn thanh bên'}
            className="hidden cursor-pointer rounded-lg p-1.5 text-zinc-400 hover:bg-zinc-100 hover:text-zinc-700 lg:inline-flex"
          >
            {sidebarCollapsed ? (
              <PanelLeftOpen className="h-4 w-4" aria-hidden="true" />
            ) : (
              <PanelLeftClose className="h-4 w-4" aria-hidden="true" />
            )}
          </button>
          <button
            type="button"
            onClick={() => setMobileMenuOpen(false)}
            aria-label="Đóng thanh điều hướng"
            className="rounded-lg p-1.5 text-zinc-500 hover:bg-zinc-100 lg:hidden"
          >
            <X className="h-5 w-5" aria-hidden="true" />
          </button>
        </div>

        <nav aria-label="Điều hướng quản trị" className="flex-1 space-y-1 p-3">
          {!sidebarCollapsed && (
            <p className="px-3 pb-1 pt-2 text-[10px] font-bold uppercase tracking-wider text-zinc-400">
              Vận hành hàng ngày
            </p>
          )}
          {visibleNavItems.map((item, idx) => {
            const Icon = item.icon;
            const active = activeTab === item.key;
            return (
              <React.Fragment key={item.key}>
                {idx === 3 && !sidebarCollapsed && (
                  <p className="px-3 pb-1 pt-4 text-[10px] font-bold uppercase tracking-wider text-zinc-400">
                    Tài chính &amp; Hệ thống
                  </p>
                )}
                <button
                  type="button"
                  onClick={() => {
                    setActiveTab(item.key);
                    setMobileMenuOpen(false);
                  }}
                  title={sidebarCollapsed ? item.label : undefined}
                  aria-current={active ? 'page' : undefined}
                  className={`flex w-full cursor-pointer items-center ${
                    sidebarCollapsed ? 'justify-center px-2' : 'justify-between px-3.5'
                  } gap-3 rounded-xl py-2.5 text-left text-sm font-medium transition-colors ${
                    active
                      ? 'bg-teal-50 text-teal-800 ring-1 ring-inset ring-teal-200/80'
                      : 'text-zinc-600 hover:bg-zinc-100 hover:text-zinc-950'
                  }`}
                >
                  <span className="flex items-center gap-3 min-w-0">
                    <Icon
                      className={`h-4 w-4 shrink-0 ${active ? 'text-teal-600' : 'text-zinc-400'}`}
                      aria-hidden="true"
                    />
                    {!sidebarCollapsed && <span className="truncate">{item.label}</span>}
                  </span>
                </button>
              </React.Fragment>
            );
          })}
        </nav>

        {/* User Footer */}
        <div className="border-t border-zinc-200 p-3">
          <div className="flex items-center gap-3 rounded-xl bg-zinc-50 p-2.5">
            <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-teal-600 text-xs font-bold text-white">
              {getInitials(user.fullName)}
            </div>
            <div className="min-w-0 flex-1">
              <p className="truncate text-xs font-semibold text-zinc-950">{user.fullName}</p>
              <p className="truncate text-[11px] text-zinc-500">{formatRoleLabel(user.role)}</p>
            </div>
            <button
              type="button"
              onClick={handleLogout}
              aria-label="Đăng xuất khỏi hệ thống"
              title="Đăng xuất"
              className="cursor-pointer rounded-lg p-1.5 text-zinc-500 transition-colors hover:bg-red-50 hover:text-red-600"
            >
              <LogOut className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>
        </div>
      </aside>

      {/* Main Content Area */}
      <div className="flex min-w-0 flex-1 flex-col">
        {/* Sticky Topbar */}
        <header className="sticky top-0 z-30 flex h-16 items-center justify-between gap-4 border-b border-zinc-200 bg-white/95 px-4 backdrop-blur sm:px-6">
          <div className="flex items-center gap-3 min-w-0">
            <button
              type="button"
              onClick={() => setMobileMenuOpen(true)}
              aria-label="Mở thanh điều hướng"
              className="rounded-lg border border-zinc-200 p-2 text-zinc-600 hover:bg-zinc-50 lg:hidden"
            >
              <Menu className="h-4 w-4" aria-hidden="true" />
            </button>
            <div className="min-w-0">
              <h1 className="truncate font-display text-base font-bold tracking-tight text-zinc-950 sm:text-lg">
                {currentNav.label}
              </h1>
              <p className="hidden truncate text-xs text-zinc-500 sm:block">{currentNav.description}</p>
            </div>
          </div>

          <div className="flex items-center gap-2.5 shrink-0">
            <div className="hidden items-center gap-2 rounded-xl border border-teal-200 bg-teal-50/70 px-3 py-1.5 sm:flex">
              <Building2 className="h-3.5 w-3.5 text-teal-700" aria-hidden="true" />
              <span className="text-xs font-semibold text-teal-900">
                Mô hình: {formatOrgTypeLabel(orgType)}
              </span>
            </div>
            <div className="hidden items-center gap-2 rounded-xl border border-zinc-200 bg-zinc-50 px-3 py-1.5 sm:flex">
              <MapPin className="h-3.5 w-3.5 text-teal-600" aria-hidden="true" />
              {singleBranch ? (
                <span className="text-xs font-semibold text-zinc-800">{singleBranch.name}</span>
              ) : (
                <>
                  <label htmlFor="branch-filter" className="sr-only">
                    Chọn chi nhánh
                  </label>
                  <select
                    id="branch-filter"
                    value={selectedBranchId}
                    onChange={(e) => setSelectedBranchId(e.target.value)}
                    className="bg-transparent text-xs font-semibold text-zinc-800 focus:outline-none"
                  >
                    <option value="ALL">Tất cả chi nhánh ({branches.length})</option>
                    {branches.map((b) => (
                      <option key={b.id} value={b.id}>
                        {b.name}
                      </option>
                    ))}
                  </select>
                </>
              )}
            </div>
            <StatusBadge label="Đồng bộ trực tuyến" tone="success" />
          </div>
        </header>

        {/* Active Panel Workspace */}
        <main className="mx-auto w-full max-w-7xl flex-1 p-4 sm:p-6 lg:p-8">
          <PanelErrorBoundary>
            {activeTab === 'audit' && (
              <AuditPresencePanel
                token={token}
                branches={branches}
                selectedBranchId={selectedBranchId}
              />
            )}
            {activeTab === 'roster' && (
              <RosterPanel
                token={token}
                branches={branches}
                userRole={user.role}
                orgType={orgType}
                selectedBranchId={selectedBranchId}
              />
            )}
            {activeTab === 'approvals' && (
              <ApprovalsPanel
                token={token}
                userRole={user.role}
                selectedBranchId={selectedBranchId}
              />
            )}
            {activeTab === 'revenue' && canViewRevenue && (
              <RevenuePanel
                token={token}
                userRole={user.role}
                branches={branches}
                selectedBranchId={selectedBranchId}
              />
            )}
            {activeTab === 'payroll' && (
              <PayrollPanel
                token={token}
                userRole={user.role}
                orgType={orgType}
                branches={branches}
                selectedBranchId={selectedBranchId}
              />
            )}
            {activeTab === 'users' && canViewUsers && (
              <UsersPanel token={token} userRole={user.role} branches={branches} />
            )}
            {activeTab === 'branches' && (
              <BranchesPanel
                token={token}
                branches={branches}
                userRole={user.role}
                orgType={orgType}
                onOrgTypeChange={setOrgType}
                onBranchUpdated={handleBranchUpdated}
                onBranchCreated={handleBranchCreated}
              />
            )}
          </PanelErrorBoundary>
        </main>
      </div>
    </div>
  );
}
