package com.smartattendance.modules.biometrics.internal.infrastructure;

import com.smartattendance.modules.biometrics.internal.application.BiometricLedger.Profile;
import com.smartattendance.modules.biometrics.internal.application.FaceEncryption;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class AesFaceEncryption implements FaceEncryption {
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private final SecureRandom random = new SecureRandom();
    private final String activeKeyId;
    private final Map<String, SecretKeySpec> keys;

    AesFaceEncryption(String activeKeyId, String configuration) {
        this.activeKeyId = activeKeyId;
        Map<String, SecretKeySpec> configuredKeys = new HashMap<>();
        for (String entry : configuration.split(",", -1)) {
            String[] key = entry.split(":", 2);
            if (key.length != 2 || !key[0].matches("[A-Za-z0-9_-]{1,40}") || configuredKeys.containsKey(key[0])) {
                throw invalidConfiguration();
            }
            byte[] decoded;
            try {
                decoded = Base64.getDecoder().decode(key[1]);
            } catch (IllegalArgumentException ignored) {
                throw invalidConfiguration();
            }
            try {
                if (decoded.length != 32) {
                    throw invalidConfiguration();
                }
                configuredKeys.put(key[0], new SecretKeySpec(decoded, "AES"));
            } finally {
                Arrays.fill(decoded, (byte) 0);
            }
        }
        if (!configuredKeys.containsKey(activeKeyId)) {
            throw invalidConfiguration();
        }
        keys = Map.copyOf(configuredKeys);
    }

    @Override
    public Encrypted encrypt(UUID tenant, UUID user, UUID profile, String model, long revision, byte[] plaintext) {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        byte[] sealed = crypt(Cipher.ENCRYPT_MODE, keys.get(activeKeyId), nonce, aad(tenant, user, profile, model, revision), plaintext);
        return new Encrypted(activeKeyId, ByteBuffer.allocate(nonce.length + sealed.length).put(nonce).put(sealed).array());
    }

    @Override
    public byte[] decrypt(UUID tenant, UUID user, Profile profile) {
        byte[] stored = profile.ciphertext();
        SecretKeySpec key = profile.keyId() == null ? null : keys.get(profile.keyId());
        if (key == null || stored.length < NONCE_BYTES + TAG_BITS / Byte.SIZE) {
            throw new IllegalStateException("Face profile encryption unavailable");
        }
        return crypt(Cipher.DECRYPT_MODE, key, Arrays.copyOf(stored, NONCE_BYTES),
                aad(tenant, user, profile.id(), profile.model(), profile.revision()),
                Arrays.copyOfRange(stored, NONCE_BYTES, stored.length));
    }

    private static byte[] crypt(int mode, SecretKeySpec key, byte[] nonce, byte[] aad, byte[] data) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(aad);
            return cipher.doFinal(data);
        } catch (GeneralSecurityException ignored) {
            throw new IllegalStateException("Face profile cryptographic operation failed");
        }
    }

    private static byte[] aad(UUID tenant, UUID user, UUID profile, String model, long revision) {
        return ("smartattendance-profile-v1\n" + tenant + "\n" + user + "\n" + profile + "\n" + model + "\n" + revision)
                .getBytes(StandardCharsets.UTF_8);
    }

    private static IllegalStateException invalidConfiguration() {
        return new IllegalStateException("Biometrics requires an active encryption key id and a valid AES-256 keyring");
    }
}
