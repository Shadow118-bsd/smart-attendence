package com.smartattendance.modules.biometrics.internal.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface BiometricLedger {
    void lock(UUID tenant, UUID user);
    Optional<Profile> profile(UUID tenant, UUID user);
    Optional<Receipt> receipt(UUID tenant, UUID user, String operation, UUID requestId);
    boolean captureUsed(UUID tenant, UUID user, UUID captureId);
    Optional<Grant> pendingGrant(UUID tenant, UUID user, long revision);
    Optional<Grant> grant(UUID tenant, UUID user, UUID approvalId);
    void saveProfile(UUID tenant, UUID user, Profile profile);
    void saveReceipt(UUID tenant, UUID user, Receipt receipt);
    void saveGrant(UUID tenant, UUID user, Grant grant);
    void consumeGrant(UUID tenant, UUID user, UUID approvalId, Instant usedAt);

    record Profile(UUID id, String model, Instant enrolledAt, long revision, boolean active, String keyId,
                   byte[] ciphertext) {
        public Profile { ciphertext=ciphertext==null?null:ciphertext.clone(); }
        @Override public byte[] ciphertext() { return ciphertext==null?null:ciphertext.clone(); }
    }

    record Receipt(String operation, UUID requestId, UUID deviceId, UUID captureId,
                   byte[] proofDigest, UUID profileId, String model, Instant enrolledAt) {
        public Receipt { proofDigest=proofDigest.clone(); }
        @Override public byte[] proofDigest() { return proofDigest.clone(); }
    }

    record Grant(UUID approvalId, UUID approverId, long profileRevision, Instant approvedAt) {}
}
