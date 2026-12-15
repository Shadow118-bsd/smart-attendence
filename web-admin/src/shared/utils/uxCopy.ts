// Chuẩn hóa UX Writing (REQ-UX-COPY): Không hiển thị enum nội bộ, mã HTTP hay thuật ngữ dev lên UI.

export function formatRoleLabel(role?: string): string {
  switch ((role || '').toUpperCase()) {
    case 'OWNER':
      return 'Chủ hệ thống';
    case 'ADMIN':
      return 'Quản trị viên';
    case 'MANAGER':
      return 'Quản lý chi nhánh';
    case 'HR':
      return 'Nhân sự';
    case 'ACCOUNTANT':
      return 'Kế toán';
    default:
      return 'Nhân viên';
  }
}

export function formatOrgTypeLabel(orgType?: string): string {
  switch ((orgType || '').toUpperCase()) {
    case 'OFFICE':
      return 'Doanh nghiệp Văn phòng';
    case 'CAFE':
      return 'Quán Cafe / F&B';
    default:
      return 'Kết hợp (Văn phòng & Cafe)';
  }
}

export function formatEmploymentLabel(type?: string): string {
  return (type || '').toUpperCase() === 'HOURLY_SHIFT'
    ? 'Lương theo giờ / ca (Part-time)'
    : 'Lương tháng cố định (Full-time)';
}

export function formatShiftPatternLabel(pattern?: string): string {
  switch ((pattern || '').toUpperCase()) {
    case 'ROTATING':
      return 'Ca xoay (Sáng / Chiều / Đêm)';
    case 'SPLIT_SHIFT':
      return 'Ca gãy (2 phân đoạn trong ngày)';
    case 'MINI_SHIFT':
      return 'Ca ngắn tự chọn (4h–6h)';
    case 'OPEN_SHIFT':
      return 'Ca mở (Tự bấm nhận ca)';
    case 'FLEXTIME':
      return 'Giờ linh hoạt (Đủ tổng giờ)';
    default:
      return 'Ca cố định / Hành chính';
  }
}

export function formatBreakPolicyLabel(policy?: string): string {
  switch ((policy || '').toUpperCase()) {
    case 'FIXED_WINDOW':
      return 'Nghỉ trưa theo khung giờ cố định';
    case 'FLEXIBLE_DURATION':
      return 'Nghỉ linh hoạt theo lượt bấm';
    case 'NONE':
      return 'Ca liên tục (không nghỉ giữa ca)';
    default:
      return 'Theo cấu hình ca';
  }
}

export function formatRequestTypeLabel(type?: string): string {
  switch ((type || '').toUpperCase()) {
    case 'LEAVE':
      return 'Nghỉ phép';
    case 'OVERTIME':
      return 'Tăng ca';
    case 'SHIFT_SWAP':
      return 'Đổi ca làm việc';
    case 'CORRECTION':
      return 'Giải trình bổ sung công';
    case 'RESIGNATION':
      return 'Nghỉ việc';
    case 'FACE_REENROLLMENT':
      return 'Đăng ký lại khuôn mặt';
    case 'LATE_CHECKOUT_REVIEW':
      return 'Xem xét giờ ra ca trễ';
    case 'LOCKED_PERIOD_ADJUSTMENT':
      return 'Điều chỉnh công kỳ đã khóa';
    default:
      return 'Yêu cầu nhân sự';
  }
}

export function formatAuditActionLabel(action?: string): string {
  switch ((action || '').toUpperCase()) {
    case 'ORG_ONBOARDED':
      return 'Khởi tạo tổ chức và chi nhánh đầu tiên';
    case 'ORG_MODE_UPDATED':
      return 'Cập nhật mô hình vận hành tổ chức';
    case 'BRANCH_CREATED':
      return 'Tạo chi nhánh mới';
    case 'BRANCH_LOCATION_WIFI_UPDATED':
      return 'Cập nhật vị trí GPS và danh sách Wi-Fi chi nhánh';
    case 'USER_LOGIN':
      return 'Đăng nhập hệ thống thành công';
    case 'USER_LOGIN_FAILED':
      return 'Đăng nhập thất bại';
    case 'LOGIN_WEB_ADMIN_DENIED':
      return 'Từ chối đăng nhập cổng quản trị (tài khoản nhân viên)';
    case 'LOGIN_DEVICE_MISMATCH':
      return 'Từ chối đăng nhập do thiết bị không khớp';
    case 'DEVICE_BOUND':
      return 'Liên kết thiết bị chấm công lần đầu';
    case 'DEVICE_RESET_REQUESTED':
      return 'Gửi yêu cầu đặt lại thiết bị chấm công';
    case 'DEVICE_RESET_APPROVED':
      return 'Phê duyệt đặt lại thiết bị chấm công';
    case 'PASSWORD_CHANGED':
      return 'Đổi mật khẩu tài khoản';
    case 'USER_CREATED':
      return 'Cấp tài khoản nhân sự mới';
    case 'USER_ACCESS_UPDATED':
      return 'Cập nhật quyền truy cập tài khoản';
    case 'SHIFT_TEMPLATE_CREATED':
      return 'Tạo mẫu ca làm việc mới';
    case 'ROSTER_BULK_ASSIGNED':
      return 'Phân ca làm việc hàng loạt';
    case 'SHIFT_SWAP_REQUESTED':
      return 'Gửi đề nghị đổi ca làm việc';
    case 'HR_REQUEST_SUBMITTED':
      return 'Gửi đơn từ nhân sự mới';
    case 'HR_REQUEST_APPROVED':
      return 'Phê duyệt đơn từ nhân sự';
    case 'HR_REQUEST_REJECTED':
      return 'Từ chối đơn từ nhân sự';
    case 'HR_REQUEST_CANCELLED':
      return 'Hủy đơn từ nhân sự';
    case 'FACE_ENROLLED':
      return 'Đăng ký khuôn mặt gốc thành công';
    case 'FACE_REENROLL_APPROVED':
      return 'Phê duyệt đăng ký lại khuôn mặt';
    case 'CHECK_IN_ACCEPTED':
      return 'Ghi nhận vào ca hợp lệ';
    case 'CHECK_OUT_ACCEPTED':
      return 'Ghi nhận ra ca hợp lệ';
    case 'BRANCH_INVITE_CREATED':
      return 'Tạo mã mời chi nhánh (hiệu lực 1 giờ)';
    case 'BRANCH_JOIN_APPROVED':
      return 'Duyệt nhân viên gia nhập chi nhánh';
    case 'BRANCH_MEMBER_UNLINKED':
      return 'Hủy liên kết nhân viên khỏi chi nhánh';
    case 'SPLIT_SHIFT_ASSIGNED':
      return 'Xếp ca gãy 2 khung giờ';
    case 'REVENUE_CREATED':
      return 'Ghi nhận doanh thu chi nhánh';
    case 'REVENUE_LOCKED':
      return 'Chốt khóa doanh thu ngày';
    case 'REVENUE_EDIT_BLOCKED_LOCKED':
      return 'Chặn sửa trực tiếp doanh thu đã khóa';
    case 'REVENUE_EDIT_REQUESTED':
      return 'Gửi yêu cầu sửa doanh thu đã khóa';
    case 'REVENUE_EDIT_APPROVED':
      return 'Chủ hệ thống duyệt sửa doanh thu';
    case 'MANUAL_TIME_ADJUSTMENT_CROSSCHECK':
      return 'Đối soát điều chỉnh giờ chấm công thủ công';
    default:
      return 'Ghi nhận hoạt động hệ thống';
  }
}

export function formatRevenueStatusLabel(status?: string): string {
  return (status || '').toUpperCase() === 'LOCKED' ? 'Đã chốt khóa' : 'Đang mở';
}

export function formatRevenueActionLabel(action?: string): string {
  switch ((action || '').toUpperCase()) {
    case 'CREATE':
      return 'Tạo mới doanh thu';
    case 'UPDATE_OPEN':
      return 'Cập nhật khi đang mở';
    case 'LOCK':
      return 'Chốt khóa doanh thu';
    case 'BLOCKED_EDIT_LOCKED':
      return 'Bị chặn sửa trực tiếp (đã khóa)';
    case 'EDIT_REQUESTED':
      return 'Gửi yêu cầu sửa kèm lý do';
    case 'EDIT_APPROVED':
      return 'Chủ hệ thống phê duyệt sửa';
    case 'EDIT_REJECTED':
      return 'Chủ hệ thống từ chối sửa';
    default:
      return 'Thao tác doanh thu';
  }
}

export function formatLaborCostStatusLabel(status?: string): string {
  switch ((status || '').toUpperCase()) {
    case 'OPTIMAL':
      return 'Tối ưu (≤ 25%)';
    case 'WARNING':
      return 'Cần theo dõi (25% – 35%)';
    case 'HIGH':
      return 'Vượt ngưỡng (> 35%)';
    default:
      return 'Chưa có doanh thu';
  }
}

export function formatAuditResultLabel(result?: string): string {
  switch ((result || '').toUpperCase()) {
    case 'DENIED':
      return 'Bị chặn';
    case 'FAILED':
      return 'Thất bại';
    default:
      return 'Thành công';
  }
}

export function formatRequestStatusLabel(status?: string): string {
  switch ((status || '').toUpperCase()) {
    case 'APPROVED':
      return 'Đã duyệt';
    case 'REJECTED':
      return 'Từ chối';
    case 'CANCELLED':
      return 'Đã hủy';
    default:
      return 'Chờ duyệt';
  }
}

export function formatMinutesAsHours(minutes: number): string {
  const safe = Math.max(0, Math.round(minutes));
  const h = Math.floor(safe / 60);
  const m = safe % 60;
  return m === 0 ? `${h} giờ` : `${h} giờ ${m} phút`;
}

export function formatVnd(amount: number): string {
  return `${new Intl.NumberFormat('vi-VN').format(Math.round(amount))} đ`;
}

export function exportRowsToCsv(filename: string, headers: string[], rows: Array<Array<string | number>>) {
  const escape = (val: string | number) => `"${String(val).replace(/"/g, '""')}"`;
  const csvLines = [
    headers.map(escape).join(','),
    ...rows.map((r) => r.map(escape).join(',')),
  ];
  const bom = '\uFEFF';
  const blob = new Blob([bom + csvLines.join('\n')], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  link.click();
  URL.revokeObjectURL(url);
}
