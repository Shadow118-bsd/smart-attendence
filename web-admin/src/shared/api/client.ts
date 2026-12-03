export interface ApiEnvelope<T> {
  success: boolean;
  data: T | null;
  error: {
    code: string;
    message: string;
    retryable: boolean;
  } | null;
}

export interface UserDto {
  id: string;
  employeeCode: string;
  fullName: string;
  email: string;
  role: string;
  employmentType: string;
}

export interface BranchDto {
  id: string;
  name: string;
  latitude: number;
  longitude: number;
  geofenceRadiusMeters: number;
  approvedBssids: string[];
  branchType?: 'OFFICE' | 'CAFE';
}

export interface ManagedUserDto {
  id: string;
  employeeCode: string;
  fullName: string;
  email: string;
  role: string;
  employmentType: string;
  defaultBranchId: string;
  defaultBranchName: string;
  active: boolean;
}

export interface OnboardingPayload {
  organizationName: string;
  orgType: OrgType;
  branchName: string;
  branchType?: 'OFFICE' | 'CAFE';
  ownerName: string;
  ownerEmail: string;
  ownerPassword: string;
}

export interface CreateUserPayload {
  fullName: string;
  email: string;
  password?: string;
  role: string;
  employmentType: 'MONTHLY_FIXED' | 'HOURLY_SHIFT';
  defaultBranchId: string;
}

export interface UpdateUserAccessPayload {
  role?: string;
  employmentType?: 'MONTHLY_FIXED' | 'HOURLY_SHIFT';
  defaultBranchId?: string;
  active?: boolean;
}

export type OrgType = 'OFFICE' | 'CAFE' | 'HYBRID';

export interface OrganizationModeDto {
  orgType: OrgType;
  organizationName: string;
  activeBranchCount: number;
}

export interface LoginData {
  accessToken: string;
  refreshToken: string;
  user: UserDto;
  assignedBranches: BranchDto[];
  orgType?: OrgType;
}

export interface WorkShiftDto {
  id: string;
  branchId: string;
  title: string;
  scheduledStartAt: string;
  scheduledEndAt: string;
  crossesMidnight: boolean;
  breakPolicy: string;
  heartbeatEnabled: boolean;
  status: string;
}

export interface HrRequestDto {
  id: string;
  requesterId: string;
  requesterName: string;
  requestType: string;
  summary: string;
  reason: string;
  status: string;
  version: number;
  createdAt: string;
}

export interface PayslipDto {
  id: string;
  periodLabel: string;
  employmentType: string;
  baseRateOrSalary: number;
  regularMinutes: number;
  otMinutes: number;
  nightMinutes: number;
  grossAmount: number;
  deductionAmount: number;
  netAmount: number;
  status: string;
}

export interface PayrollRunData {
  payrollRunId: string;
  periodStart: string;
  periodEnd: string;
  payslipCount: number;
  status: string;
}

export interface LivePresenceItemDto {
  initials: string;
  fullName: string;
  detailLine: string;
  status: string;
  statusLabel: string;
  branchId?: string;
}

export interface LivePresenceSummaryDto {
  inShiftCount: number;
  onBreakCount: number;
  tempOutCount: number;
  warningCount: number;
  currentShiftLabel: string;
  items: LivePresenceItemDto[];
}

export interface DirectoryEmployeeDto {
  id: string;
  initials: string;
  fullName: string;
  employeeCode: string;
  roleTitle: string;
  department: string;
  workplace: string;
  presenceStatus: string;
  presenceLabel: string;
  phoneNumber: string;
}

export interface PayslipLineItemDto {
  label: string;
  amountLabel: string;
  tone: string;
}

export interface PayslipDetailDto {
  periodLabel: string;
  mode: string;
  netAmountLabel: string;
  summaryLine: string;
  items: PayslipLineItemDto[];
}

const API_BASE = process.env.NEXT_PUBLIC_API_BASE_URL || 'http://localhost:8080/api/v1';

async function requestJson<T>(
  path: string,
  options: {
    method?: 'GET' | 'POST' | 'PUT';
    token?: string;
    body?: unknown;
    signal?: AbortSignal;
  } = {}
): Promise<T> {
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
  };
  if (options.token) {
    headers['Authorization'] = `Bearer ${options.token}`;
  }

  const res = await fetch(`${API_BASE}${path}`, {
    method: options.method || 'GET',
    headers,
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
    signal: options.signal,
  });

  const payload = (await res.json().catch(() => null)) as ApiEnvelope<T> | null;
  if (!res.ok || !payload || !payload.success || payload.data === null) {
    const friendly =
      payload?.error?.message ||
      (res.status === 401
        ? 'Phiên đăng nhập đã hết hạn hoặc thông tin chưa chính xác.'
        : res.status === 403
          ? 'Tài khoản hiện tại không có quyền thực hiện thao tác này.'
          : res.status === 409
            ? 'Dữ liệu vừa được cập nhật bởi người khác. Vui lòng tải lại.'
            : 'Không thể kết nối máy chủ. Vui lòng thử lại.');
    throw new Error(friendly);
  }
  return payload.data;
}

export const webAdminApi = {
  login(email: string, password: string, signal?: AbortSignal) {
    return requestJson<LoginData>('/auth/login', {
      method: 'POST',
      body: { email, password, clientPlatform: 'WEB_ADMIN' },
      signal,
    });
  },
  onboardOrganization(body: OnboardingPayload, signal?: AbortSignal) {
    return requestJson<LoginData>('/organizations/onboarding', {
      method: 'POST',
      body,
      signal,
    });
  },
  getUsers(token: string, signal?: AbortSignal) {
    return requestJson<ManagedUserDto[]>('/users', { token, signal });
  },
  createUser(token: string, body: CreateUserPayload) {
    return requestJson<ManagedUserDto>('/users', {
      method: 'POST',
      token,
      body,
    });
  },
  updateUserAccess(token: string, userId: string, body: UpdateUserAccessPayload) {
    return requestJson<ManagedUserDto>(`/users/${userId}/access`, {
      method: 'PUT',
      token,
      body,
    });
  },
  updateBranchLocationWifi(
    token: string,
    branchId: string,
    body: { latitude: number; longitude: number; geofenceRadiusMeters: number; approvedBssids: string[] }
  ) {
    return requestJson<BranchDto>(`/branches/${branchId}/location-wifi`, {
      method: 'PUT',
      token,
      body,
    });
  },
  getUpcomingShifts(token: string, signal?: AbortSignal) {
    return requestJson<WorkShiftDto[]>('/shifts/my-upcoming', { token, signal });
  },
  getPendingApprovals(token: string, signal?: AbortSignal) {
    return requestJson<HrRequestDto[]>('/approvals/pending', { token, signal });
  },
  decideApproval(
    token: string,
    id: string,
    body: { decision: 'APPROVE' | 'REJECT'; expectedVersion: number; comment: string }
  ) {
    return requestJson<HrRequestDto>(`/approvals/${id}/decision`, {
      method: 'POST',
      token,
      body,
    });
  },
  runPayroll(token: string, body: { periodStart: string; periodEnd: string }) {
    return requestJson<PayrollRunData>('/payroll/runs', {
      method: 'POST',
      token,
      body,
    });
  },
  getMyPayslips(token: string, signal?: AbortSignal) {
    return requestJson<PayslipDto[]>('/payroll/my-payslips', { token, signal });
  },
  getPayslipDetails(token: string, signal?: AbortSignal) {
    return requestJson<PayslipDetailDto[]>('/payroll/my-payslip-details', { token, signal });
  },
  getLivePresence(token: string, signal?: AbortSignal) {
    return requestJson<LivePresenceSummaryDto>('/manager/live-presence', { token, signal });
  },
  getDirectory(token: string, signal?: AbortSignal) {
    return requestJson<DirectoryEmployeeDto[]>('/directory/employees', { token, signal });
  },
  getOrgMode(token: string, signal?: AbortSignal) {
    return requestJson<OrganizationModeDto>('/organizations/mode', { token, signal });
  },
  updateOrgMode(token: string, body: { orgType: OrgType; organizationName?: string }) {
    return requestJson<OrganizationModeDto>('/organizations/mode', {
      method: 'PUT',
      token,
      body,
    });
  },
};
