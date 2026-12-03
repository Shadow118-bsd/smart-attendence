# Web Admin — SmartAttendance v2 (Next.js / React TypeScript)

Trang quản trị màn hình rộng dành cho **Chủ quán Cafe, Quản lý chi nhánh, HR và Kế toán**.

## Cấu Trúc Feature-Based (`src/features/`)
* `onboarding/` — Tạo Tổ chức (`OFFICE` | `CAFE`), cấu hình Chi nhánh & Wi-Fi BSSID.
* `roster/` — Xếp lịch ca tuần (hỗ trợ ca hành chính, ca gãy 4h–6h, ca đêm qua 00:00, `BreakPolicy`).
* `approvals/` — Duyệt đơn nghỉ phép, OT, đổi ca (`ShiftSwap`), và **Giải trình / Bổ sung công** (`AttendanceCorrection`).
* `payroll/` — Cấu hình chính sách lương (`MONTHLY_FIXED` vs `HOURLY_SHIFT`), chạy `PayrollRun` và xuất Excel/PDF bảng lương.
* `audit/` — Tra cứu nhật ký kiểm toán 6 trường bất biến (`audit_logs`) & duyệt Reset thiết bị (`Device Binding`).
