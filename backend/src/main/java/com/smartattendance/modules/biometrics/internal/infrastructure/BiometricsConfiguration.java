package com.smartattendance.modules.biometrics.internal.infrastructure;

import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort;
import com.smartattendance.modules.biometrics.internal.application.BiometricsService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.util.Optional;

@Configuration(proxyBeanMethods = false)
@Profile("!dev-stub")
@ConditionalOnProperty(name = "app.biometrics.enabled", havingValue = "true")
class BiometricsConfiguration {
    @Bean
    BiometricsService biometricsService(JdbcTemplate jdbc, Optional<BiometricPlatformPort> platform,
                                       @Value("${app.biometrics.key-id:}") String keyId,
                                       @Value("${app.biometrics.keys:}") String keys,
                                       @Value("${app.biometrics.model:sface-2021dec-mlkit5-v1}") String model,
                                       @Value("${app.biometrics.dimensions:128}") int dimensions) {
        return new BiometricsService(new JdbcBiometricLedger(jdbc), new AesFaceEncryption(keyId, keys),
                platform, Clock.systemUTC(), model, dimensions);
    }
}
