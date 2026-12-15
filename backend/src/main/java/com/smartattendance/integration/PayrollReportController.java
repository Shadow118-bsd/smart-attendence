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
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Web Admin payroll report endpoint delegating strictly to M3 PayrollQueryPort.report(...)
 * and enriching employee/branch display metadata via M2 TenantIdentityPort.
 */
@RestController
@Profile("!dev-stub")
@RequestMapping("/api/v1/payroll")
public class PayrollReportController {

    private final ObjectProvider<PayrollQueryPort> payrollQueryProvider;
    private final TenantIdentityPort identityPort;

    public PayrollReportController(
            ObjectProvider<PayrollQueryPort> payrollQueryProvider,
            TenantIdentityPort identityPort
    ) {
        this.payrollQueryProvider = payrollQueryProvider;
        this.identityPort = identityPort;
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

        List<PayrollQueryPort.Report> reports;
        try {
            reports = payrollQuery.report(from, to, branchId);
        } catch (SecurityException ex) {
            throw AppException.forbidden("PAYROLL_FORBIDDEN", "Bạn không có quyền xem bảng lương ở phạm vi này.");
        }

        Map<UUID, UserIdentityDto> users = identityPort.findUsersByIds(
                principal.tenantId(),
                reports.stream().map(PayrollQueryPort.Report::employeeId).distinct().toList()
        );
        Map<UUID, String> branchNames = identityPort.findBranchesByTenant(principal.tenantId()).stream()
                .collect(Collectors.toMap(BranchSummaryDto::id, BranchSummaryDto::name, (a, b) -> a));

        List<PayrollReportRowDto> rows = reports.stream().map(r -> {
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
