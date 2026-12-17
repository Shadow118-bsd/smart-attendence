package com.smartattendance.integration;

import com.smartattendance.modules.identity_tenant.contracts.BranchSummaryDto;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.modules.identity_tenant.contracts.UserIdentityDto;
import com.smartattendance.modules.payroll.contracts.PayrollQueryPort;
import com.smartattendance.shared.ApiEnvelope;
import com.smartattendance.shared.error.AppException;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Web Admin & Mobile payroll report and active policy-assignment metadata endpoint
 * delegating strictly to M3 PayrollQueryPort.report(...) and enriching via M2 TenantIdentityPort.
 */
@RestController
@Profile("!dev-stub")
@RequestMapping("/api/v1/payroll")
public class PayrollReportController {

    private final ObjectProvider<PayrollQueryPort> payrollQueryProvider;
    private final TenantIdentityPort identityPort;
    private final JdbcOperations jdbc;

    public PayrollReportController(
            ObjectProvider<PayrollQueryPort> payrollQueryProvider,
            TenantIdentityPort identityPort,
            JdbcOperations jdbc
    ) {
        this.payrollQueryProvider = payrollQueryProvider;
        this.identityPort = identityPort;
        this.jdbc = jdbc;
    }

    @GetMapping("/reports")
    public ApiEnvelope<List<PayrollReportRowDto>> getPayrollReports(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID branchId
    ) {
        PayrollQueryPort payrollQuery = payrollQueryProvider.getIfAvailable();
        if (payrollQuery == null) {
            throw AppException.serviceUnavailable(
                    "PAYROLL_SERVICE_UNAVAILABLE",
                    "Phân hệ tính lương chưa sẵn sàng trên máy chủ."
            );
        }
        if (to.isBefore(from)) {
            throw AppException.badRequest("INVALID_DATE_RANGE", "Ngày kết thúc phải sau hoặc bằng ngày bắt đầu.");
        }

        String actorRole = principal.role() == null ? "EMPLOYEE" : principal.role().trim().toUpperCase(Locale.ROOT);
        boolean isManager = "MANAGER".equals(actorRole);
        UUID mgrBranch = principal.defaultBranchId();
        if (isManager && branchId != null && (mgrBranch == null || !mgrBranch.equals(branchId))) {
            throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Quản lý chi nhánh chỉ được xem bảng lương nhân viên thuộc chi nhánh phụ trách.");
        }
        UUID effectiveBranch = isManager ? mgrBranch : branchId;

        List<PayrollQueryPort.Report> reports;
        try {
            reports = payrollQuery.report(from, to, effectiveBranch);
        } catch (SecurityException ex) {
            throw AppException.forbidden("PAYROLL_FORBIDDEN", "Bạn không có quyền xem bảng lương ở phạm vi này.");
        }

        Map<UUID, UserIdentityDto> users = identityPort.findUsersByIds(
                principal.tenantId(),
                reports.stream().map(PayrollQueryPort.Report::employeeId).distinct().toList()
        );
        Map<UUID, String> branchNames = identityPort.findBranchesByTenant(principal.tenantId()).stream()
                .collect(Collectors.toMap(BranchSummaryDto::id, BranchSummaryDto::name, (a, b) -> a));

        // MANAGER chỉ được xem bảng công/lương của nhân viên (EMPLOYEE) thuộc chi nhánh mình, tuyệt đối không thấy Kế toán/HR/Owner/Admin
        List<PayrollReportRowDto> rows = reports.stream()
                .filter(r -> {
                    if (!isManager) return true;
                    UserIdentityDto u = users.get(r.employeeId());
                    return u != null
                            && "EMPLOYEE".equalsIgnoreCase(u.role())
                            && mgrBranch != null
                            && mgrBranch.equals(u.defaultBranchId());
                })
                .map(r -> {
            UserIdentityDto u = users.get(r.employeeId());
            PayrollQueryPort.Slip slip = r.completeSlip();
            int regMin = slip != null ? slip.regularMinutes()
                    : Math.toIntExact(r.entries().stream().mapToLong(PayrollQueryPort.Entry::regularSeconds).sum() / 60);
            int otMin = slip != null ? slip.otMinutes()
                    : Math.toIntExact(r.entries().stream().mapToLong(PayrollQueryPort.Entry::otSeconds).sum() / 60);
            int nightMin = slip != null ? slip.nightMinutes()
                    : Math.toIntExact(r.entries().stream().mapToLong(PayrollQueryPort.Entry::nightSeconds).sum() / 60);
            int lateMin = r.entries().stream().mapToInt(PayrollQueryPort.Entry::lateMinutes).sum();
            return new PayrollReportRowDto(
                    r.payslipId().toString(),
                    r.employeeId().toString(),
                    u != null ? u.employeeCode() : "",
                    u != null ? u.fullName() : "Nhân sự",
                    u != null ? u.employmentType() : (slip != null ? slip.employmentType() : "MONTHLY_FIXED"),
                    r.managingBranch() != null ? r.managingBranch().toString() : null,
                    r.managingBranch() != null ? branchNames.getOrDefault(r.managingBranch(), "") : "",
                    slip != null ? slip.periodLabel() : (from + " – " + to),
                    slip != null ? slip.baseRateOrSalary() : null,
                    regMin,
                    otMin,
                    nightMin,
                    lateMin,
                    slip != null ? slip.grossAmount() : null,
                    slip != null ? slip.deductionAmount() : null,
                    slip != null ? slip.netAmount() : null,
                    slip != null ? slip.status() : "PARTIAL",
                    slip == null
            );
        }).toList();

        return ApiEnvelope.ok(rows, "live");
    }

    /**
     * Trả về metadata các chính sách lương đang hiệu lực trong kỳ (policyId, version, chế độ)
     * để Android & Web Admin cập nhật lại mức lương bằng đúng policyId + version mà không bị 409 conflict.
     */
    @GetMapping("/policies")
    @PreAuthorize("hasAnyRole('OWNER','HR','ACCOUNTANT','MANAGER')")
    public ApiEnvelope<List<ActivePolicyAssignmentDto>> getActivePolicyAssignments(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        if (to.isBefore(from)) {
            throw AppException.badRequest("INVALID_DATE_RANGE", "Ngày kết thúc phải sau hoặc bằng ngày bắt đầu.");
        }

        String role = principal.role() == null ? "EMPLOYEE" : principal.role().trim().toUpperCase(Locale.ROOT);
        Set<UUID> allowedUserIds = null;
        if ("MANAGER".equals(role)) {
            UUID mgrBranch = principal.defaultBranchId();
            if (mgrBranch == null) {
                return ApiEnvelope.ok(List.of(), "live");
            }
            allowedUserIds = identityPort.findActiveUsersByTenant(principal.tenantId()).stream()
                    .filter(u -> mgrBranch.equals(u.defaultBranchId()) && "EMPLOYEE".equalsIgnoreCase(u.role()))
                    .map(UserIdentityDto::id)
                    .collect(Collectors.toSet());
        }

        List<ActivePolicyAssignmentDto> all = jdbc.query(
                """
                SELECT a.user_id,
                       p.id AS policy_id,
                       p.version,
                       p.employment_type,
                       p.rounding_rule,
                       a.valid_from,
                       a.valid_to,
                       (SELECT COUNT(*) FROM payroll_assignments a2
                        WHERE a2.tenant_id = p.tenant_id AND a2.policy_id = p.id) AS assigned_count
                FROM payroll_assignments a
                JOIN pay_policies p ON p.tenant_id = a.tenant_id AND p.id = a.policy_id
                WHERE a.tenant_id = ?
                  AND a.valid_from <= ?
                  AND a.valid_to >= ?
                ORDER BY a.valid_from DESC, p.version DESC
                """,
                (rs, rowNum) -> {
                    Date vf = rs.getDate("valid_from");
                    Date vt = rs.getDate("valid_to");
                    return new ActivePolicyAssignmentDto(
                            rs.getObject("user_id", UUID.class).toString(),
                            rs.getObject("policy_id", UUID.class).toString(),
                            rs.getLong("version"),
                            rs.getString("employment_type"),
                            rs.getString("rounding_rule"),
                            vf != null ? vf.toLocalDate().toString() : from.toString(),
                            vt != null ? vt.toLocalDate().toString() : to.toString(),
                            rs.getInt("assigned_count")
                    );
                },
                principal.tenantId(),
                Date.valueOf(to),
                Date.valueOf(from)
        );

        if (allowedUserIds != null) {
            Set<UUID> scope = allowedUserIds;
            all = all.stream()
                    .filter(item -> scope.contains(UUID.fromString(item.employeeId())))
                    .toList();
        }
        return ApiEnvelope.ok(all, "live");
    }

    public record ActivePolicyAssignmentDto(
            String employeeId,
            String policyId,
            long version,
            String employmentType,
            String roundingRule,
            String validFrom,
            String validTo,
            int assignedCount
    ) {}

    public record PayrollReportRowDto(
            String payslipId,
            String employeeId,
            String employeeCode,
            String employeeName,
            String employmentType,
            String branchId,
            String branchName,
            String periodLabel,
            BigDecimal baseRateOrSalary,
            int regularMinutes,
            int otMinutes,
            int nightMinutes,
            int lateMinutes,
            BigDecimal grossAmount,
            BigDecimal deductionAmount,
            BigDecimal netAmount,
            String status,
            boolean partialSlice
    ) {}
}
