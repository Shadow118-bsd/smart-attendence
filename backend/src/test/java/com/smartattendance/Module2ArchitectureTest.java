package com.smartattendance;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Module 2 Architecture Gate: enforces private internal/ boundaries, Inward DIP,
 * framework-free domain models, and contract-only composition root integration.
 */
@AnalyzeClasses(packages = "com.smartattendance", importOptions = ImportOption.DoNotIncludeTests.class)
public class Module2ArchitectureTest {

    @ArchTest
    static final ArchRule identity_tenant_internals_are_private = noClasses()
            .that().resideOutsideOfPackage("..modules.identity_tenant..")
            .should().dependOnClassesThat().resideInAPackage("..modules.identity_tenant.internal..");

    @ArchTest
    static final ArchRule scheduling_internals_are_private = noClasses()
            .that().resideOutsideOfPackage("..modules.scheduling..")
            .should().dependOnClassesThat().resideInAPackage("..modules.scheduling.internal..");

    @ArchTest
    static final ArchRule requests_approvals_internals_are_private = noClasses()
            .that().resideOutsideOfPackage("..modules.requests_approvals..")
            .should().dependOnClassesThat().resideInAPackage("..modules.requests_approvals.internal..");

    @ArchTest
    static final ArchRule audit_notifications_internals_are_private = noClasses()
            .that().resideOutsideOfPackage("..modules.audit_notifications..")
            .should().dependOnClassesThat().resideInAPackage("..modules.audit_notifications.internal..");

    @ArchTest
    static final ArchRule cafe_revenue_internals_are_private = noClasses()
            .that().resideOutsideOfPackage("..modules.cafe_revenue..")
            .should().dependOnClassesThat().resideInAPackage("..modules.cafe_revenue.internal..");

    @ArchTest
    static final ArchRule shared_never_depends_on_modules_or_integration = noClasses()
            .that().resideInAPackage("..shared..")
            .should().dependOnClassesThat().resideInAnyPackage("..modules..", "..integration..");

    @ArchTest
    static final ArchRule m2_domain_stays_pure_java = classes()
            .that().resideInAnyPackage(
                    "..modules.identity_tenant.internal.domain..",
                    "..modules.scheduling.internal.domain..",
                    "..modules.requests_approvals.internal.domain..",
                    "..modules.audit_notifications.internal.domain..",
                    "..modules.cafe_revenue.internal.domain.."
            )
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "..contracts..", "..internal.domain..");

    @ArchTest
    static final ArchRule m2_application_obeys_inward_dip = noClasses()
            .that().resideInAnyPackage(
                    "..modules.identity_tenant.internal.application..",
                    "..modules.scheduling.internal.application..",
                    "..modules.requests_approvals.internal.application..",
                    "..modules.audit_notifications.internal.application..",
                    "..modules.cafe_revenue.internal.application.."
            )
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..internal.infrastructure..",
                    "jakarta.persistence..",
                    "org.springframework.data..",
                    "jakarta.servlet.."
            );

    @ArchTest
    static final ArchRule integration_composition_root_uses_only_contracts = noClasses()
            .that().resideInAPackage("..integration..")
            .should().dependOnClassesThat().resideInAPackage("..modules..internal..");
}
