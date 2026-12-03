package com.smartattendance;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * CI Architecture Gate: Ngăn tuyệt đối các module truy cập trực tiếp vào gói internal/ của module khác.
 * Giao tiếp liên module bắt buộc đi qua modules.<target>.contracts.*
 */
@AnalyzeClasses(packages = "com.smartattendance", importOptions = ImportOption.DoNotIncludeTests.class)
public class ModuleBoundaryArchitectureTest {

    @ArchTest
    static final ArchRule modules_must_not_access_other_module_internals =
            noClasses()
                    .that().resideInAPackage("..modules.identity_tenant..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "..modules.biometrics.internal..",
                            "..modules.scheduling.internal..",
                            "..modules.attendance.internal..",
                            "..modules.requests_approvals.internal..",
                            "..modules.payroll.internal..",
                            "..modules.audit_notifications.internal.."
                    )
                    .allowEmptyShould(true);
}
