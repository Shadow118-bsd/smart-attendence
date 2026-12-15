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
  address?: string | null;
  latitude: number;
  longitude: number;
  geofenceRadiusMeters: number;
  approvedBssids: string[];
  branchType?: 'OFFICE' | 'CAFE';
  closingTime?: string | null;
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
  branchLocked?: boolean;
  joinStatus?: string;
  hourlyRate?: number | null;
  jobTitle?: string | null;
  displayNameWithTitle?: string;
}

export interface OnboardingPayload {
  organizationName: string;
  orgType: OrgType;
  branchName: string;
  branchType?: 'OFFICE' | 'CAFE';
  ownerName: string;
  ownerEmail: string;
  ownerPassword: string;
  seedDemoData?: boolean;
  closingTime?: string;
}

export interface CreateUserPayload {
  fullName: string;
  email: string;
  password?: string;
  role: string;
  employmentType: 'MONTHLY_FIXED' | 'HOURLY_SHIFT';
  defaultBranchId: string;
  hourlyRate?: number;
  jobTitle?: string;
  branchLocked?: boolean;
}

export interface UpdateUserAccessPayload {
  role?: string;
  employmentType?: 'MONTHLY_FIXED' | 'HOURLY_SHIFT';
  defaultBranchId?: string;
  active?: boolean;
  branchLocked?: boolean;
  hourlyRate?: number;
  jobTitle?: string;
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
  userId?: string;
  employeeName?: string;
  title: string;
  scheduledStartAt: string;
  scheduledEndAt: string;
  crossesMidnight: boolean;
  breakPolicy: string;
  heartbeatEnabled: boolean;
  status: string;
  splitGroupId?: string | null;
}

export interface AssignSplitShiftPayload {
  userId: string;
  branchId: string;
  shiftTemplateId?: string;
  segment1StartAt: string;
  segment1EndAt: string;
  segment2StartAt: string;
  segment2EndAt: string;
}

export interface BranchInviteDto {
  id: string;
  branchId: string;
  branchName: string;
  code: string;
  createdBy: string;
  createdByName: string;
  requiresApproval: boolean;
  status: 'ACTIVE' | 'EXPIRED' | 'REVOKED' | string;
  expiresAt: string;
  createdAt: string;
}

export interface MemberJoinLogDto {
  id: string;
  userId: string;
  fullName: string;
  email: string;
  jobTitle?: string | null;
  displayNameWithTitle: string;
  branchId: string;
  branchName: string;
  inviteCode?: string | null;
  invitedByName?: string | null;
  approvedByName?: string | null;
  status: 'PENDING' | 'APPROVED' | 'REJECTED' | 'UNLINKED' | string;
  joinedAt: string;
  unlinkedAt?: string | null;
  unlinkedByName?: string | null;
  reason?: string | null;
}

export interface ManualAdjustmentAuditDto {
  requestId: string;
  requestType: string;
  employeeId: string;
  employeeDisplay: string;
  branchId: string | null;
  branchName: string;
  summary: string;
  employeeReason: string;
  approverId: string | null;
  approverName: string;
  approverComment: string;
  adjustedTimeRange: string;
  decidedAt: string;
}

export interface DailyRevenueDto {
  id: string;
  branchId: string;
  branchName: string;
  revenueDate: string;
  totalRevenue: number;
  orderCount: number;
  status: 'OPEN' | 'LOCKED' | string;
  daysOpen: number;
  overdueTier: string;
  alert3dSent: boolean;
  alert7dSent: boolean;
  note?: string | null;
  recordedByName: string;
  lockedByName?: string | null;
  lockedAt?: string | null;
  version: number;
}

export interface RevenueChangeLogDto {
  id: string;
  revenueId: string;
  action: string;
  oldValue: number | null;
  newValue: number | null;
  reason?: string | null;
  actorName: string;
  approvedByName?: string | null;
  createdAt: string;
}

export interface RevenueEditRequestDto {
  id: string;
  revenueId: string;
  branchId: string;
  branchName: string;
  revenueDate: string;
  currentRevenue: number;
  proposedRevenue: number;
  proposedOrderCount: number;
  reason: string;
  status: 'PENDING' | 'APPROVED' | 'REJECTED' | string;
  requestedByName: string;
  decidedByName?: string | null;
  decisionNote?: string | null;
  decidedAt?: string | null;
  version: number;
  createdAt: string;
}

export interface OverdueRevenueAlertDto {
  revenueId: string;
  branchId: string;
  branchName: string;
  revenueDate: string;
  totalRevenue: number;
  daysOpen: number;
  alertTier: string;
  message: string;
}

export interface BranchStaffMemberDto {
  id: string;
  employeeCode: string;
  fullName: string;
  jobTitle?: string | null;
  displayNameWithTitle: string;
  role: string;
  employmentType: string;
  hourlyRate?: number | null;
  branchLocked: boolean;
}

export interface BranchRevenueBreakdownDto {
  branchId: string;
  branchName: string;
  address?: string | null;
  branchType: string;
  closingTime?: string | null;
  geofenceRadiusMeters: number;
  approvedWifiCount: number;
  totalRevenue: number;
  lockedRevenue: number;
  openRevenue: number;
  orderCount: number;
  payrollCost: number;
  laborCostPercent: number | null;
  laborCostStatus: string;
  staffCount: number;
  staff: BranchStaffMemberDto[];
}

export interface RevenueSummaryDto {
  fromDate: string;
  toDate: string;
  totalRevenue: number;
  lockedRevenue: number;
  openRevenue: number;
  totalOrders: number;
  lockedCount: number;
  openCount: number;
  totalPayrollCost: number;
  laborCostPercent: number | null;
  laborCostStatus: string;
  overdueAlerts: OverdueRevenueAlertDto[];
  dailySeries: Array<{
    date: string;
    totalRevenue: number;
    lockedRevenue: number;
    openRevenue: number;
    orderCount: number;
  }>;
  branches: BranchRevenueBreakdownDto[];
  revenues: DailyRevenueDto[];
}

export interface CreateBranchPayload {
  name: string;
  address?: string;
  latitude: number;
  longitude: number;
  geofenceRadiusMeters: number;
  branchType: 'OFFICE' | 'CAFE';
  approvedBssids: string[];
}

export interface RosterItemPayload {
  userId: string;
  branchId: string;
  shiftTemplateId?: string;
  scheduledStartAt: string;
  scheduledEndAt: string;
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

export interface ShiftTemplateDto {
  id: string;
  branchId: string | null;
  branchType: string | null;
  name: string;
  shiftPattern: string;
  minRestMinutesBetweenShifts: number;
  startTime: string;
  endTime: string;
  crossesMidnight: boolean;
  breakPolicy: string;
  breakStartTime: string | null;
  breakEndTime: string | null;
  maxBreakMinutes: number | null;
  heartbeatEnabled: boolean;
  heartbeatIntervalMinutes: number;
}

export interface CreateShiftTemplatePayload {
  name: string;
  branchId?: string;
  branchType?: 'OFFICE' | 'CAFE';
  shiftPattern?: string;
  minRestMinutesBetweenShifts?: number;
  startTime: string;
  endTime: string;
  crossesMidnight: boolean;
  breakPolicy: string;
  breakStartTime?: string;
  breakEndTime?: string;
  maxBreakMinutes?: number;
  heartbeatEnabled?: boolean;
  heartbeatIntervalMinutes?: number;
}

export interface AuditLogEntryDto {
  id: string;
  actorId: string | null;
  action: string;
  resourceType: string;
  resourceId: string;
  result: string;
  context: Record<string, unknown>;
  createdAt: string;
}

export interface PayslipDetailDto {
  periodLabel: string;
  mode: string;
  netAmountLabel: string;
  summaryLine: string;
  items: PayslipLineItemDto[];
}

export interface PayrollReportRowDto {
  payslipId: string;
  employeeId: string;
  employeeCode: string;
  employeeName: string;
  employmentType: 'MONTHLY_FIXED' | 'HOURLY_SHIFT' | string;
  branchId: string | null;
  branchName: string;
  periodLabel: string;
  baseRateOrSalary: number | null;
  regularMinutes: number;
  otMinutes: number;
  nightMinutes: number;
  lateMinutes: number;
  grossAmount: number | null;
  deductionAmount: number | null;
  netAmount: number | null;
  status: string;
  partialSlice: boolean;
}

export interface PayrollPreviewIssueDto {
  shiftId: string | null;
  reason: string;
}

export interface PayrollPreviewEmployeeDto {
  employeeId: string;
  due: string;
  issues: PayrollPreviewIssueDto[];
}

export interface PayrollPreviewDto {
  previewVersion: string;
  employees: PayrollPreviewEmployeeDto[];
}

export interface PayPolicyPayload {
  name: string;
  employmentType: 'MONTHLY_FIXED' | 'HOURLY_SHIFT';
  baseRate: number;
  roundingRule: 'ACTUAL_MINUTES' | 'ROUND_15_MIN' | 'PER_SHIFT_FLAT';
  effectiveFrom: string;
  effectiveTo: string;
  employeeIds: string[];
  version: number;
}

export interface PayPolicyUpdatedDto {
  id: string;
  version: number;
}

export interface ActivePolicyAssignmentDto {
  employeeId: string;
  policyId: string;
  version: number;
  employmentType: 'MONTHLY_FIXED' | 'HOURLY_SHIFT' | string;
  roundingRule: 'ACTUAL_MINUTES' | 'ROUND_15_MIN' | 'PER_SHIFT_FLAT' | string;
  validFrom: string;
  validTo: string;
  assignedCount: number;
}

const API_BASE = process.env.NEXT_PUBLIC_API_BASE_URL || 'http://localhost:8080/api/v1';

async function requestJson<T>(
  path: string,
  options: {
    method?: 'GET' | 'POST' | 'PUT';
    token?: string;
    headers?: Record<string, string>;
    body?: unknown;
    signal?: AbortSignal;
  } = {}
): Promise<T> {
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(options.headers || {}),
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
          : res.status === 404
            ? 'Tính năng hoặc dữ liệu này hiện chưa sẵn sàng trên hệ thống.'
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
  logout(token: string, refreshToken?: string | null) {
    return requestJson<{ loggedOut: boolean }>('/auth/logout', {
      method: 'POST',
      token,
      body: refreshToken ? { refreshToken } : undefined,
    });
  },
  onboardOrganization(body: OnboardingPayload, signal?: AbortSignal) {
    return requestJson<LoginData>('/organizations/onboarding', {
      method: 'POST',
      body,
      signal,
    });
  },
  getBranches(token: string, signal?: AbortSignal) {
    return requestJson<BranchDto[]>('/branches', { token, signal });
  },
  createBranch(token: string, body: CreateBranchPayload) {
    return requestJson<BranchDto>('/branches', {
      method: 'POST',
      token,
      body,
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
  updateUserPayRate(
    token: string,
    userId: string,
    body: { employmentType?: 'MONTHLY_FIXED' | 'HOURLY_SHIFT'; hourlyRate?: number }
  ) {
    return requestJson<ManagedUserDto>(`/users/${userId}/pay-rate`, {
      method: 'PUT',
      token,
      body,
    });
  },
  approveDeviceReset(token: string, userId: string) {
    return requestJson<{ userId: string; revokedDevices: number; revokedSessions: number }>(
      `/devices/${userId}/approve-reset`,
      { method: 'POST', token }
    );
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
  getBranchShifts(token: string, branchId: string, signal?: AbortSignal) {
    return requestJson<WorkShiftDto[]>(`/branches/${branchId}/shifts`, { token, signal });
  },
  bulkAssignRoster(token: string, items: RosterItemPayload[]) {
    return requestJson<WorkShiftDto[]>('/shifts/roster/bulk', {
      method: 'POST',
      token,
      body: { items },
    });
  },
  getShiftTemplates(token: string, branchId?: string, signal?: AbortSignal) {
    const qs = branchId && branchId !== 'ALL' ? `?branchId=${encodeURIComponent(branchId)}` : '';
    return requestJson<ShiftTemplateDto[]>(`/shifts/templates${qs}`, { token, signal });
  },
  createShiftTemplate(token: string, body: CreateShiftTemplatePayload) {
    return requestJson<ShiftTemplateDto>('/shifts/templates', {
      method: 'POST',
      token,
      body,
    });
  },
  getAuditLogs(token: string, limit = 30, signal?: AbortSignal) {
    return requestJson<AuditLogEntryDto[]>(`/audit-logs?limit=${limit}`, { token, signal });
  },
  getPendingApprovals(token: string, branchId?: string, signal?: AbortSignal) {
    const qs = branchId && branchId !== 'ALL' ? `?branchId=${encodeURIComponent(branchId)}` : '';
    return requestJson<HrRequestDto[]>(`/approvals/pending${qs}`, { token, signal });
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
  getPayrollReports(
    token: string,
    from: string,
    to: string,
    branchId?: string,
    signal?: AbortSignal
  ) {
    const params = new URLSearchParams({ from, to });
    if (branchId && branchId !== 'ALL') {
      params.set('branchId', branchId);
    }
    return requestJson<PayrollReportRowDto[]>(`/payroll/reports?${params.toString()}`, {
      token,
      signal,
    });
  },
  previewPayrollRun(
    token: string,
    body: { periodStart: string; periodEnd: string; branchId?: string | null }
  ) {
    return requestJson<PayrollPreviewDto>('/payroll/runs/preview', {
      method: 'POST',
      token,
      body: {
        periodStart: body.periodStart,
        periodEnd: body.periodEnd,
        branchId: body.branchId && body.branchId !== 'ALL' ? body.branchId : null,
      },
    });
  },
  runPayroll(
    token: string,
    body: {
      periodStart: string;
      periodEnd: string;
      branchId?: string | null;
      previewVersion?: string | null;
      employeeIds?: string[] | null;
    },
    idempotencyKey?: string
  ) {
    const key =
      idempotencyKey ||
      (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
        ? crypto.randomUUID()
        : '00000000-0000-4000-8000-000000000001');
    return requestJson<PayrollRunData>('/payroll/runs', {
      method: 'POST',
      token,
      headers: { 'Idempotency-Key': key },
      body: {
        periodStart: body.periodStart,
        periodEnd: body.periodEnd,
        branchId: body.branchId && body.branchId !== 'ALL' ? body.branchId : null,
        previewVersion: body.previewVersion || null,
        employeeIds: body.employeeIds || null,
      },
    });
  },
  upsertPayPolicy(
    token: string,
    policyId: string,
    body: PayPolicyPayload,
    idempotencyKey?: string
  ) {
    const key =
      idempotencyKey ||
      (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
        ? crypto.randomUUID()
        : '00000000-0000-4000-8000-000000000002');
    return requestJson<PayPolicyUpdatedDto>(`/payroll/policies/${policyId}`, {
      method: 'PUT',
      token,
      headers: { 'Idempotency-Key': key },
      body,
    });
  },
  getMyPayslips(token: string, signal?: AbortSignal) {
    return requestJson<PayslipDto[]>('/payroll/my-payslips', { token, signal });
  },
  getPayslipDetails(token: string, signal?: AbortSignal) {
    return requestJson<PayslipDetailDto[]>('/payroll/my-payslip-details', { token, signal });
  },
  getLivePresence(token: string, branchId?: string, signal?: AbortSignal) {
    const qs = branchId && branchId !== 'ALL' ? `?branchId=${encodeURIComponent(branchId)}` : '';
    return requestJson<LivePresenceSummaryDto>(`/manager/live-presence${qs}`, { token, signal });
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
  createBranchInvite(token: string, branchId: string, requiresApproval = true) {
    return requestJson<BranchInviteDto>(`/branches/${branchId}/invites`, {
      method: 'POST',
      token,
      body: { requiresApproval },
    });
  },
  getBranchInvites(token: string, branchId?: string, signal?: AbortSignal) {
    const qs = branchId && branchId !== 'ALL' ? `?branchId=${encodeURIComponent(branchId)}` : '';
    return requestJson<BranchInviteDto[]>(`/branches/invites${qs}`, { token, signal });
  },
  revokeBranchInvite(token: string, inviteId: string) {
    return requestJson<BranchInviteDto>(`/branches/invites/${inviteId}/revoke`, {
      method: 'POST',
      token,
    });
  },
  getJoinRequests(token: string, branchId?: string, status?: string, signal?: AbortSignal) {
    const params = new URLSearchParams();
    if (branchId && branchId !== 'ALL') params.set('branchId', branchId);
    if (status) params.set('status', status);
    const qs = params.toString() ? `?${params.toString()}` : '';
    return requestJson<MemberJoinLogDto[]>(`/branches/join-requests${qs}`, { token, signal });
  },
  decideJoinRequest(
    token: string,
    joinLogId: string,
    body: { decision: 'APPROVE' | 'REJECT'; reason?: string; hourlyRate?: number; jobTitle?: string }
  ) {
    return requestJson<MemberJoinLogDto>(`/branches/join-requests/${joinLogId}/decision`, {
      method: 'POST',
      token,
      body,
    });
  },
  unlinkBranchMember(token: string, userId: string, body: { reason: string; deactivateUser?: boolean }) {
    return requestJson<MemberJoinLogDto>(`/users/${userId}/unlink-branch`, {
      method: 'POST',
      token,
      body,
    });
  },
  assignSplitShift(token: string, body: AssignSplitShiftPayload) {
    return requestJson<WorkShiftDto[]>('/shifts/roster/split', {
      method: 'POST',
      token,
      body,
    });
  },
  getManualAdjustments(token: string, branchId?: string, signal?: AbortSignal) {
    const qs = branchId && branchId !== 'ALL' ? `?branchId=${encodeURIComponent(branchId)}` : '';
    return requestJson<ManualAdjustmentAuditDto[]>(`/approvals/manual-adjustments${qs}`, { token, signal });
  },
  getRevenueSummary(token: string, from: string, to: string, branchId?: string, signal?: AbortSignal) {
    const params = new URLSearchParams({ from, to });
    if (branchId && branchId !== 'ALL') params.set('branchId', branchId);
    return requestJson<RevenueSummaryDto>(`/revenues/summary?${params.toString()}`, { token, signal });
  },
  upsertRevenue(
    token: string,
    body: { branchId: string; revenueDate: string; totalRevenue: number; orderCount: number; note?: string }
  ) {
    return requestJson<DailyRevenueDto>('/revenues', {
      method: 'POST',
      token,
      body,
    });
  },
  lockRevenue(token: string, revenueId: string, expectedVersion: number) {
    return requestJson<DailyRevenueDto>(`/revenues/${revenueId}/lock`, {
      method: 'POST',
      token,
      body: { expectedVersion },
    });
  },
  requestEditRevenue(
    token: string,
    revenueId: string,
    body: { proposedRevenue: number; proposedOrderCount: number; reason: string }
  ) {
    return requestJson<RevenueEditRequestDto>(`/revenues/${revenueId}/edit-requests`, {
      method: 'POST',
      token,
      body,
    });
  },
  getRevenueEditRequests(token: string, status?: string, signal?: AbortSignal) {
    const qs = status ? `?status=${encodeURIComponent(status)}` : '';
    return requestJson<RevenueEditRequestDto[]>(`/revenues/edit-requests${qs}`, { token, signal });
  },
  decideRevenueEditRequest(
    token: string,
    requestId: string,
    body: { decision: 'APPROVE' | 'REJECT'; expectedVersion: number; decisionNote?: string }
  ) {
    return requestJson<RevenueEditRequestDto>(`/revenues/edit-requests/${requestId}/decision`, {
      method: 'POST',
      token,
      body,
    });
  },
  getRevenueHistory(token: string, revenueId: string, signal?: AbortSignal) {
    return requestJson<RevenueChangeLogDto[]>(`/revenues/${revenueId}/history`, { token, signal });
  },
  checkOverdueRevenues(token: string) {
    return requestJson<{ alertsTriggered: number; overdueEntries: OverdueRevenueAlertDto[] }>(
      '/revenues/check-overdue',
      { method: 'POST', token }
    );
  },
  getActivePayPolicies(token: string, from: string, to: string, signal?: AbortSignal) {
    const qs = new URLSearchParams({ from, to });
    return requestJson<ActivePolicyAssignmentDto[]>(`/payroll/policies?${qs.toString()}`, {
      token,
      signal,
    });
  },
};
