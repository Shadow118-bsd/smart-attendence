package com.smartattendance;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * CI Architecture Gate: Ngăn tuyệt đối các module truy cập trực tiếp vào gói internal/ của module khác.
 * Giao tiếp liên module bắt buộc đi qua modules.<target>.contracts.*
 */
@AnalyzeClasses(packages = "com.smartattendance", importOptions = ImportOption.DoNotIncludeTests.class)
public class ModuleBoundaryArchitectureTest {

    @ArchTest
    static final ArchRule biometrics_internals_are_private = noClasses()
            .that().resideOutsideOfPackage("..modules.biometrics..")
            .should().dependOnClassesThat().resideInAPackage("..modules.biometrics.internal..");

    @ArchTest
    static final ArchRule attendance_internals_are_private = noClasses()
            .that().resideOutsideOfPackage("..modules.attendance..")
            .should().dependOnClassesThat().resideInAPackage("..modules.attendance.internal..");

    @ArchTest
    static final ArchRule feature_modules_are_acyclic = slices().matching("..modules.(*)..").should().beFreeOfCycles();

    @ArchTest
    static final ArchRule m3_domain_stays_framework_free = classes()
            .that().resideInAnyPackage("..biometrics.internal.domain..", "..attendance.internal.domain..", "..payroll.internal.domain..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "..contracts..", "..internal.domain..");

    @ArchTest
    static final ArchRule payroll_internals_are_private = noClasses()
            .that().resideOutsideOfPackage("..modules.payroll..")
            .should().dependOnClassesThat().resideInAPackage("..modules.payroll.internal..");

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
