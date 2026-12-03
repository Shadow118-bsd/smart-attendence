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
    default:
      return 'Yêu cầu nhân sự';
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
