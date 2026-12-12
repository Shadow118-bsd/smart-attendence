package com.smartattendance.modules.biometrics.internal.infrastructure;

import com.smartattendance.modules.biometrics.contracts.BiometricFailure;
import com.smartattendance.modules.biometrics.contracts.FaceEvidence;
import com.smartattendance.modules.biometrics.internal.application.BiometricLedger.Profile;
import com.smartattendance.modules.biometrics.internal.domain.FaceSamples;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class FaceProtectionTest {
    private final Instant now = Instant.parse("2026-12-11T01:00:00Z");

    @Test
    void br001ChecksCosineOnServerAtThreshold() {
        byte[] reference = vector(1f, 0f);
        assertThat(FaceSamples.match(reference, vector(1f, 0f))).isTrue();
        assertThat(FaceSamples.match(reference, vector(0.85f, 0.5267827f))).isTrue();
        assertThat(FaceSamples.match(reference, vector(0.849f, 0.528392f))).isFalse();
        assertThat(FaceSamples.match(reference, vector(0f, 1f))).isFalse();
        assertThat(FaceSamples.match(reference, vector(-1f, 0f))).isFalse();
    }

    @Test
    void rejectsNonfiniteZeroVectorAndInvalidLiveness() {
        assertThatThrownBy(() -> vector(Float.NaN, 1f)).isInstanceOf(BiometricFailure.class);
        assertThatThrownBy(() -> vector(0f, -0f)).isInstanceOf(BiometricFailure.class);
        assertThatThrownBy(() -> FaceSamples.serialize(new FaceEvidence(
                UUID.randomUUID(), now, "fixture", List.of(1f, 0f), false, 0, "abc")))
                .isInstanceOf(BiometricFailure.class);
        assertThatThrownBy(() -> FaceSamples.serialize(new FaceEvidence(
                UUID.randomUUID(), now, "fixture", List.of(1f, 0f), true, 31, "abc")))
                .isInstanceOf(BiometricFailure.class);
    }

    @Test
    void br002EncryptsWithPerWriteNonceAndRejectsWrongTenantOrRevision() {
        String first = Base64.getEncoder().encodeToString(new byte[32]);
        byte[] another = new byte[32];
        another[0] = 1;
        String second = Base64.getEncoder().encodeToString(another);
        AesFaceEncryption firstKey = new AesFaceEncryption("test-first", "test-first:" + first);
        AesFaceEncryption rotated = new AesFaceEncryption("test-second", "test-first:" + first + ",test-second:" + second);
        UUID tenant = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        byte[] raw = vector(1f, 0f);
        var ciphertext = firstKey.encrypt(tenant, user, id, "fixture", 1, raw);
        var sameInput = firstKey.encrypt(tenant, user, id, "fixture", 1, raw);
        assertThat(ciphertext.bytes()).isNotEqualTo(sameInput.bytes()).isNotEqualTo(raw);
        Profile profile = new Profile(id, "fixture", now, 1, true, ciphertext.keyId(), ciphertext.bytes());
        assertThat(rotated.decrypt(tenant, user, profile)).containsExactly(raw);
        assertThatThrownBy(() -> rotated.decrypt(UUID.randomUUID(), user, profile)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> rotated.decrypt(tenant, user,
                new Profile(id, "fixture", now, 2, true, ciphertext.keyId(), ciphertext.bytes())))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AesFaceEncryption("test-first", "test-first:invalid"))
                .isInstanceOf(IllegalStateException.class).hasMessageNotContaining("invalid");
    }

    private byte[] vector(float first, float second) {
        return FaceSamples.serialize(new FaceEvidence(UUID.randomUUID(), now, "fixture",
                List.of(first, second), true, 30, "abc"));
    }
}
