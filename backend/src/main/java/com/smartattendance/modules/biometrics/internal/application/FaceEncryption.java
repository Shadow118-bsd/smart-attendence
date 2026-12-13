package com.smartattendance.modules.biometrics.internal.application;

import java.util.UUID;

public interface FaceEncryption {
    Encrypted encrypt(UUID tenant, UUID user, UUID profile, String model, long revision, byte[] plaintext);
    byte[] decrypt(UUID tenant, UUID user, BiometricLedger.Profile profile);

    record Encrypted(String keyId, byte[] bytes) {
        public Encrypted { bytes=bytes.clone(); }
        @Override public byte[] bytes() { return bytes.clone(); }
    }
}
