package com.smartattendance.integration;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DeferredImportSelector;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.core.type.AnnotationMetadata;

/**
 * Registers M2->M3 composition-root adapter beans in the deferred configuration phase,
 * ensuring @ConditionalOnMissingBean honors @TestConfiguration overrides (e.g. M3PostgresTest).
 */
@Configuration(proxyBeanMethods = false)
@Profile("!dev-stub")
@Import(M2PlatformIntegrationConfiguration.DeferredSelector.class)
public class M2PlatformIntegrationConfiguration {

    static class DeferredSelector implements DeferredImportSelector {
        @Override
        public String[] selectImports(AnnotationMetadata importingClassMetadata) {
            return new String[]{M2PlatformIntegrationBeans.class.getName()};
        }
    }
}
