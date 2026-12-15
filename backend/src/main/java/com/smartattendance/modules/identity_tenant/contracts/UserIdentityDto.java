package com.smartattendance.modules.identity_tenant.contracts;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;

public record UserIdentityDto(
        UUID id,
        UUID tenantId,
        String employeeCode,
        String fullName,
        String email,
        String role,
        String employmentType,
        UUID defaultBranchId,
        boolean active,
        boolean branchLocked,
        String joinStatus,
        BigDecimal hourlyRate,
        String jobTitle
) {
    public String displayNameWithTitle() {
        String title = (jobTitle != null && !jobTitle.isBlank()) ? jobTitle.trim() : defaultRoleTitle(role);
        String name = fullName == null ? "" : fullName.trim();
        return name.isEmpty() ? title : name + " - " + title;
    }

    private static String defaultRoleTitle(String role) {
        if (role == null) return "Nhân viên";
        return switch (role.trim().toUpperCase(Locale.ROOT)) {
            case "OWNER" -> "Chủ hệ thống";
            case "ADMIN" -> "Quản trị viên";
            case "HR" -> "Nhân sự";
            case "ACCOUNTANT" -> "Kế toán";
            case "MANAGER" -> "Quản lý chi nhánh";
            default -> "Nhân viên";
        };
    }
}
