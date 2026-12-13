## MODULE: Bảng công và tiền lương (payroll) — M3

Phạm vi M3 gồm nghiệp vụ và API backend. M1 phụ trách giao diện Android. M2 phụ trách Web Admin, xuất Excel/PDF, duyệt đơn, lưu audit và gửi thông báo. Chuyển khoản ngân hàng nằm ngoài phạm vi. Đường dẫn nguồn dưới đây tính từ docs/ trừ AGENTS.md ở gốc.

### 1. Phạm vi và quyền

- [ ] 1.1. OWNER và ADMIN cấu hình chính sách lương trong tổ chức của mình. (Nguồn: BUSINESS_MODULES.md §vai trò OWNER / ADMIN)
- [ ] 1.2. Chỉ OWNER, ADMIN, HR, ACCOUNTANT và MANAGER được chạy kỳ lương trên Web Admin. (Nguồn: TEAM_MODULE_SPLIT.md §Phân quyền Endpoint, API_CONTRACTS.md §E)
- [ ] 1.3. Mọi lần tính, đọc và cung cấp dữ liệu báo cáo phải giới hạn theo tổ chức và phạm vi chi nhánh được giao, kể cả khi lọc từng cơ sở ở HYBRID. (Nguồn: BUSINESS_MODULES.md §FR-007, TC-007, TEAM_MODULE_SPLIT.md §Phân quyền Endpoint)
- [ ] 1.4. Nhân viên trên mobile chỉ được đọc công và lương của chính mình theo danh tính đã xác thực và thiết bị đã liên kết. (Nguồn: BUSINESS_MODULES.md §EMPLOYEE, API_CONTRACTS.md §Auth)

### 2. Tổng hợp công

- [ ] 2.1. Bảng công phản ánh các ca được phân sau khi xét đổi ca và nghỉ hợp lệ, phân biệt các đoạn ca gãy và ghi nhận đúng ca qua nửa đêm theo múi giờ tổ chức. (Nguồn: BUSINESS_MODULES.md §Trục 2, TC-007, DATABASE_ERD.md §2, modules/attendance/REQUIREMENTS.md §2.2, 2.14)
- [ ] 2.2. Chỉ cập nhật công từ giải trình đã duyệt với đủ hai mốc thực tế hoặc đã xác minh. Không tự điền giờ theo lịch khi thiếu mốc. (Nguồn: BUSINESS_MODULES.md §FR-005, modules/attendance/REQUIREMENTS.md §4.5, 4.13)
- [ ] 2.3. Check-out hợp lệ trong hạn sau tự đóng cập nhật giờ thực tế nếu công còn mở. Khi đã duyệt điều chỉnh hoặc chốt, lượt đó chuyển quản lý xem xét và giữ nguyên công đã xác nhận. (Nguồn: BUSINESS_MODULES.md §TC-010, API_CONTRACTS.md §D)
- [ ] 2.4. Cảnh báo hiện diện, đi muộn, về sớm, nghỉ hoặc ra ngoài quá giờ không tự thay đổi chính sách công hay phát sinh khoản trừ do cảnh báo. (Nguồn: modules/attendance/REQUIREMENTS.md §2.12, 2.20, 2.26)

### 3. Tính lương

- [ ] 3.1. Tính theo loại hợp đồng và chính sách của từng nhân viên độc lập với loại hình tổ chức, kể cả hai chế độ cùng tồn tại tại một quán. (Nguồn: BUSINESS_MODULES.md §Trục 3, FR-006, TC-006, TC-007)
- [ ] 3.2. MONTHLY_FIXED tính từ lương tháng cố định, xét đi muộn, phép năm và tăng ca. (Nguồn: ARCHITECTURE_MAP.md §luồng Payroll, BUSINESS_MODULES.md §FR-006)
- [ ] 3.3. HOURLY_SHIFT hỗ trợ tính theo phút thực tế, làm tròn đối xứng 15 phút hoặc khoán theo ca tùy chính sách. (Nguồn: BUSINESS_MODULES.md §Trục 3, FR-006)
- [ ] 3.4. Áp dụng phụ cấp đêm +30%, OT ngày thường 150%, ngày nghỉ tuần 200%, lễ Tết 300% và OT đêm lễ Tết 390%. (Nguồn: BUSINESS_MODULES.md §Trục 3, FR-006)
- [ ] 3.5. Phiếu lương thể hiện phút thường, tăng ca, làm đêm, tổng thu nhập, khoản khấu trừ và thực lĩnh của từng người theo kỳ. (Nguồn: DATABASE_ERD.md §payroll, BUSINESS_MODULES.md §TC-006)

### 4. Chốt và tra cứu

- [ ] 4.1. Người có quyền chạy kỳ tuần hoặc tháng qua POST /api/v1/payroll/runs. Trạng thái kỳ thuộc DRAFT, LOCKED, PAID. (Nguồn: ARCHITECTURE_MAP.md §luồng Payroll, API_CONTRACTS.md §E, DATABASE_ERD.md §payroll)
- [ ] 4.2. Chốt công, sinh phiếu và ghi audit phải nhất quán trong giao dịch, không để lại kết quả dở dang hoặc chốt trùng khi chạy đồng thời. (Nguồn: TEAM_MODULE_SPLIT.md §Slice 3, AGENTS.md §Risk Gateways, DATABASE_ERD.md §2)
- [ ] 4.3. Mỗi yêu cầu thay đổi lương cần Idempotency-Key UUID. Khi gửi lại cùng yêu cầu đã hoàn tất, người có quyền nhận lại kết quả cũ. (Nguồn: API_CONTRACTS.md §Auth, rules/domains/backend-architecture.md §REQ-DB-03)
- [ ] 4.4. Mọi sửa đổi công, lương có dấu vết bất biến. Mỗi lần chốt thành công có đúng một bản ghi gồm người thực hiện, hành động, tài nguyên, thời điểm, kết quả và ngữ cảnh. (Nguồn: BUSINESS_MODULES.md §HR / ACCOUNTANT, BR-006, TC-006)
- [ ] 4.5. Khi phát hành phiếu, chuyển thông tin cần thiết cho bộ phận gửi thông báo tới đúng nhân viên. (Nguồn: ARCHITECTURE_MAP.md §luồng Payroll, TEAM_MODULE_SPLIT.md §Slice 3)
- [ ] 4.6. Nhân viên xem được bảng công tổng hợp và chi tiết qua my-timesheets và my-timesheet-details. (Nguồn: API_CONTRACTS.md §E, TEAM_MODULE_SPLIT.md §Slice 3)
- [ ] 4.7. Nhân viên xem được phiếu và chi tiết theo đúng chế độ lương qua my-payslips và my-payslip-details. (Nguồn: API_CONTRACTS.md §E, BUSINESS_MODULES.md §FR-007)
- [ ] 4.8. Web Admin có thể lấy dữ liệu bảng lương đúng phạm vi để hiển thị và xuất Excel/PDF qua tích hợp với M2. (Nguồn: TEAM_MODULE_SPLIT.md §Member 3, Slice 3, ARCHITECTURE_MAP.md §PayrollQueryPort)
- [ ] 4.9. Dữ liệu lương nhạy cảm được mã hóa khi lưu trữ. Nhật ký vận hành không chứa thông tin cá nhân thô hoặc token. (Nguồn: rules/00-CORE_PRINCIPLES.md §0.2, rules/domains/security-and-auth.md §REQ-LOG-02)
