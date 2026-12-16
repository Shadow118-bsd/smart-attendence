package com.smartattendance.m3;

import com.smartattendance.modules.biometrics.contracts.BiometricFailure;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort;
import com.smartattendance.modules.biometrics.internal.application.BiometricLedger;
import com.smartattendance.modules.biometrics.internal.application.BiometricsService;
import com.smartattendance.modules.biometrics.internal.application.FaceEncryption;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.security.interfaces.ECPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BiometricCaptureTimeTest {
    @ParameterizedTest
    @ValueSource(longs = {119999, 120000, 120001})
    void enrollmentClockSkewIsInclusiveToTheMillisecond(long deltaMillis) throws Exception {
        Instant now = Instant.parse("2026-12-16T00:00:00Z");
        UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), device = UUID.randomUUID();
        UUID request = UUID.randomUUID();
        var key = SignedFaceFixture.signingKey();
        var proof = new SignedFaceFixture(tenant, user, device, key).sign("ENROLL", request,
                now.plusMillis(deltaMillis), UUID.randomUUID(), "fixture", List.of(1f, 0f), 0);
        var platform = mock(BiometricPlatformPort.class);
        when(platform.authenticatedActor(any())).thenReturn(Optional.of(new BiometricPlatformPort.Actor(tenant, user)));
        when(platform.activeDeviceKey(tenant, user, device)).thenReturn(Optional.of((ECPublicKey) key.getPublic()));
        var ledger = mock(BiometricLedger.class);
        var encryption = mock(FaceEncryption.class);
        when(encryption.encrypt(any(), any(), any(), any(), anyLong(), any()))
                .thenReturn(new FaceEncryption.Encrypted("test", new byte[1]));
        var service = new BiometricsService(ledger, encryption, Optional.of(platform),
                Clock.fixed(now, ZoneOffset.UTC), "fixture", 2);
        if (deltaMillis <= 120000) {
            assertThat(service.enroll(() -> "employee", device, request, proof).status()).isEqualTo("ACTIVE");
            verify(ledger).saveProfile(eq(tenant), eq(user), any());
        } else {
            assertThatThrownBy(() -> service.enroll(() -> "employee", device, request, proof))
                    .isInstanceOf(BiometricFailure.class).hasMessage("INVALID_FACE_EVIDENCE");
            verifyNoInteractions(encryption);
            verify(ledger, never()).saveProfile(any(), any(), any());
        }
    }
}
