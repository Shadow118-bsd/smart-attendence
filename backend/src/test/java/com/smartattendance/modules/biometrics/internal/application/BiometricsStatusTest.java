package com.smartattendance.modules.biometrics.internal.application;

import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort.Actor;
import com.smartattendance.modules.biometrics.internal.application.BiometricLedger.Grant;
import com.smartattendance.modules.biometrics.internal.application.BiometricLedger.Profile;
import com.smartattendance.modules.biometrics.internal.application.BiometricsService.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.security.Principal;
import java.security.interfaces.ECPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BiometricsStatusTest {
    private static final Instant ENROLLED_AT = Instant.parse("2026-12-11T00:00:00Z");
    private static final String CURRENT_MODEL = "model-v2";
    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID device = UUID.randomUUID();
    private final UUID profileId = UUID.randomUUID();
    private final Principal principal = () -> "employee";
    private final BiometricLedger ledger = mock(BiometricLedger.class);
    private BiometricsService biometrics;

    @BeforeEach
    void boundDevice() {
        var platform = mock(BiometricPlatformPort.class);
        when(platform.authenticatedActor(principal)).thenReturn(Optional.of(new Actor(tenant, user)));
        when(platform.activeDeviceKey(tenant, user, device)).thenReturn(Optional.of(mock(ECPublicKey.class)));
        biometrics = new BiometricsService(ledger, mock(FaceEncryption.class), Optional.of(platform),
                Clock.fixed(ENROLLED_AT, ZoneOffset.UTC), CURRENT_MODEL, 2);
    }

    @Test
    void rejectsInvalidModelOrDimensionsBeforeUse() {
        var encryption=mock(FaceEncryption.class);
        for (int size:new int[]{1,2049}) {
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                    () -> new BiometricsService(ledger,encryption,Optional.empty(),Clock.systemUTC(),CURRENT_MODEL,size));
        }
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> new BiometricsService(ledger,encryption,Optional.empty(),Clock.systemUTC(),"bad model",128));
        new BiometricsService(ledger,encryption,Optional.empty(),Clock.systemUTC(),CURRENT_MODEL,2048);
    }

    @Test
    void fr002AccountWithoutAProfileCanEnrollFirstSample() {
        assertThat(biometrics.status(principal, device)).isEqualTo(new Status(null, "NOT_ENROLLED", null, null, false));
    }

    @Test
    void fr002ActiveCompatibleProfileIsEnrolled() {
        storeProfile(CURRENT_MODEL, true, "current-key");
        assertThat(biometrics.status(principal, device))
                .isEqualTo(new Status(profileId, "ENROLLED", CURRENT_MODEL, ENROLLED_AT, false));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "model-v2, true, NULL",
            "model-v1, true, old-key",
            "model-v2, false, current-key"
    })
    void fr002ExistingUnusableProfileNeedsReenrollment(String model, boolean active, String keyId) {
        storeProfile(model, active, keyId);
        assertThat(biometrics.status(principal, device))
                .isEqualTo(new Status(profileId, "REENROLLMENT_REQUIRED", model, ENROLLED_AT, false));
    }

    @Test
    void fr002LegacyProfileRemainsUnusableWhileApprovedReplacementIsPending() {
        storeProfile(CURRENT_MODEL, true, null);
        when(ledger.pendingGrant(tenant, user, 1))
                .thenReturn(Optional.of(new Grant(UUID.randomUUID(), UUID.randomUUID(), 1, ENROLLED_AT)));

        assertThat(biometrics.status(principal, device))
                .isEqualTo(new Status(profileId, "REENROLLMENT_REQUIRED", CURRENT_MODEL, ENROLLED_AT, true));
    }

    private void storeProfile(String model, boolean active, String keyId) {
        when(ledger.profile(tenant, user))
                .thenReturn(Optional.of(new Profile(profileId, model, ENROLLED_AT, 1, active, keyId, new byte[0])));
    }
}
