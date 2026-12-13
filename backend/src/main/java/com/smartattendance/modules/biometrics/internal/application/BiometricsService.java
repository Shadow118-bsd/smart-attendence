package com.smartattendance.modules.biometrics.internal.application;

import com.smartattendance.modules.biometrics.contracts.BiometricFailure;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort.Actor;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort.AuditEntry;
import com.smartattendance.modules.biometrics.contracts.BiometricReenrollmentPort;
import com.smartattendance.modules.biometrics.contracts.BiometricVerificationPort;
import com.smartattendance.modules.biometrics.contracts.FaceEvidence;
import com.smartattendance.modules.biometrics.internal.domain.FaceSamples;
import com.smartattendance.shared.TimeOrderedUuid;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.Principal;
import java.security.interfaces.ECPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.smartattendance.modules.biometrics.contracts.BiometricFailure.Code.*;
import static com.smartattendance.modules.biometrics.internal.application.BiometricLedger.*;

public class BiometricsService implements BiometricVerificationPort, BiometricReenrollmentPort {
    private final BiometricLedger ledger;
    private final FaceEncryption encryption;
    private final Optional<BiometricPlatformPort> platformPort;
    private final Clock clock;
    private final String model;
    private final int dimensions;

    public BiometricsService(BiometricLedger ledger, FaceEncryption encryption,
                             Optional<BiometricPlatformPort> platformPort, Clock clock,
                             String model, int dimensions) {
        this(ledger, encryption, platformPort, clock, new Model(model, dimensions));
    }

    private record Model(String version, int dimensions) {
        private Model {
            if (!FaceSamples.VERSION.matcher(version).matches() || dimensions < 2 || dimensions > FaceSamples.MAX_DIMENSIONS) {
                throw new IllegalStateException("Biometrics requires a supported model version and vector length");
            }
        }
    }

    private BiometricsService(BiometricLedger ledger, FaceEncryption encryption,
                              Optional<BiometricPlatformPort> platformPort, Clock clock, Model configuration) {
        this.ledger = ledger;
        this.encryption = encryption;
        this.platformPort = platformPort;
        this.clock = clock;
        this.model = configuration.version();
        this.dimensions = configuration.dimensions();
    }

    @Transactional(readOnly = true)
    public Status status(Principal principal, UUID deviceId) {
        Actor actor = authenticatedActor(principal);
        requireDevice(platform(), actor, deviceId);
        Profile profile = ledger.profile(actor.tenantId(), actor.userId()).orElse(null);
        if (profile == null) {
            return new Status(null, "NOT_ENROLLED", null, null, false);
        }
        boolean canReplace = ledger.pendingGrant(actor.tenantId(), actor.userId(), profile.revision()).isPresent();
        String state = profile.active() && supportsCurrentModel(profile) ? "ENROLLED" : "REENROLLMENT_REQUIRED";
        return new Status(profile.id(), state, profile.model(), profile.enrolledAt(), canReplace);
    }

    @Transactional
    public Enrollment enroll(Principal principal, UUID device, UUID requestId, FaceEvidence face) {
        Actor actor = authenticatedActor(principal);
        BiometricPlatformPort platform = platform();
        ECPublicKey key = requireDevice(platform, actor, device);
        byte[] vector = FaceSamples.serialize(face);
        try {
            byte[] proof = CaptureSignature.verify(key, actor, device, Operation.ENROLL.name(), requestId, face, vector);
            ledger.lock(actor.tenantId(), actor.userId());
            Receipt existing = receipt(actor, Operation.ENROLL, requestId);
            if (existing != null) {
                checkReceipt(existing, device, proof);
                return new Enrollment(existing.profileId(), "ACTIVE", existing.model(), existing.enrolledAt());
            }
            validateNewCapture(actor, face, vector);
            Profile current = ledger.profile(actor.tenantId(), actor.userId()).orElse(null);
            Grant grant = current == null ? null : ledger.pendingGrant(actor.tenantId(), actor.userId(), current.revision())
                    .orElseThrow(() -> new BiometricFailure(FACE_ALREADY_ENROLLED));
            if (grant != null && face.capturedAt().isBefore(grant.approvedAt())) {
                throw new BiometricFailure(INVALID_FACE_EVIDENCE);
            }
            Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
            UUID profileId = current == null ? TimeOrderedUuid.create(now) : current.id();
            long revision = current == null ? 1 : current.revision() + 1;
            FaceEncryption.Encrypted encrypted = encryption.encrypt(actor.tenantId(), actor.userId(), profileId, model, revision, vector);
            Profile saved = new Profile(profileId, model, now, revision, true,
                    encrypted.keyId(), encrypted.bytes());
            ledger.saveProfile(actor.tenantId(), actor.userId(), saved);
            saveReceipt(actor, Operation.ENROLL, requestId, device, face, proof, saved);
            if (grant != null) {
                ledger.consumeGrant(actor.tenantId(), actor.userId(), grant.approvalId(), now);
            }
            platform.appendAudit(actor.tenantId(), new AuditEntry(actor.userId(),
                    grant == null ? "FACE_ENROLLED" : "FACE_REENROLLED", profileId, now, "SUCCESS",
                    grant == null ? Map.of() : Map.of("approvalId", grant.approvalId().toString())));
            return new Enrollment(profileId, "ACTIVE", model, now);
        } finally {
            Arrays.fill(vector, (byte) 0);
        }
    }

    // BR-001 and BR-005. Receipt rolls back with its attendance mutation.
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void verify(Attempt attempt) {
        if (attempt.operation() == Operation.ENROLL || attempt.evidence() == null
                || !attempt.capturedAt().equals(attempt.evidence().capturedAt())) {
            throw new BiometricFailure(INVALID_FACE_EVIDENCE);
        }
        Actor actor = new Actor(attempt.tenantId(), attempt.userId());
        ECPublicKey key = requireDevice(platform(), actor, attempt.deviceId());
        FaceEvidence face = attempt.evidence();
        byte[] vector = FaceSamples.serialize(face);
        try {
            byte[] proof = CaptureSignature.verify(key, actor, attempt.deviceId(), attempt.operation().name(),
                    attempt.eventId(), face, vector);
            ledger.lock(actor.tenantId(), actor.userId());
            Receipt replay = receipt(actor, attempt.operation(), attempt.eventId());
            if (replay != null) {
                checkReceipt(replay, attempt.deviceId(), proof);
                return;
            }
            validateNewCapture(actor, face, vector);
            Profile profile = ledger.profile(actor.tenantId(), actor.userId()).filter(Profile::active)
                    .orElseThrow(() -> new BiometricFailure(FACE_PROFILE_REQUIRED));
            if (!supportsCurrentModel(profile)) {
                throw new BiometricFailure(FACE_MODEL_MISMATCH);
            }
            byte[] reference = encryption.decrypt(actor.tenantId(), actor.userId(), profile);
            try {
                if (!FaceSamples.match(reference, vector)) {
                    throw new BiometricFailure(FACE_NOT_MATCHED);
                }
            } finally {
                Arrays.fill(reference, (byte) 0);
            }
            saveReceipt(actor, attempt.operation(), attempt.eventId(), attempt.deviceId(), face, proof, profile);
        } finally {
            Arrays.fill(vector, (byte) 0);
        }
    }

    // BR-006. M2 grants permission only as part of its approved request and checks branch scope.
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void approve(UUID tenant, UUID user, UUID approver, UUID approvalId) {
        BiometricPlatformPort platform = platform();
        if (user.equals(approver) || !platform.canApproveReenrollment(tenant, approver, user)) {
            throw new BiometricFailure(FORBIDDEN);
        }
        ledger.lock(tenant, user);
        Grant existing = ledger.grant(tenant, user, approvalId).orElse(null);
        if (existing != null) {
            if (!existing.approverId().equals(approver)) {
                throw new BiometricFailure(IDEMPOTENCY_CONFLICT);
            }
            return;
        }
        Profile profile = ledger.profile(tenant, user).orElseThrow(() -> new BiometricFailure(FACE_PROFILE_REQUIRED));
        if (ledger.pendingGrant(tenant, user, profile.revision()).isPresent()) {
            throw new BiometricFailure(IDEMPOTENCY_CONFLICT);
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        ledger.saveGrant(tenant, user, new Grant(approvalId, approver, profile.revision(), now));
        platform.appendAudit(tenant, new AuditEntry(approver, "FACE_REENROLLMENT_APPROVED", profile.id(), now,
                "SUCCESS", Map.of("approvalId", approvalId.toString())));
    }

    private Actor authenticatedActor(Principal principal) {
        if (principal == null) {
            throw new BiometricFailure(AUTHENTICATION_REQUIRED);
        }
        return platform().authenticatedActor(principal).orElseThrow(() -> new BiometricFailure(AUTHENTICATION_REQUIRED));
    }

    private BiometricPlatformPort platform() {
        return platformPort.orElseThrow(() -> new BiometricFailure(SERVICE_UNAVAILABLE));
    }

    private static ECPublicKey requireDevice(BiometricPlatformPort platform, Actor actor, UUID device) {
        if (device == null) {
            throw new BiometricFailure(DEVICE_MISMATCH);
        }
        return platform.activeDeviceKey(actor.tenantId(), actor.userId(), device)
                .orElseThrow(() -> new BiometricFailure(DEVICE_MISMATCH));
    }

    private Receipt receipt(Actor actor, Operation operation, UUID requestId) {
        return ledger.receipt(actor.tenantId(), actor.userId(), operation.name(), requestId).orElse(null);
    }

    private boolean supportsCurrentModel(Profile profile) {
        return profile.keyId() != null && model.equals(profile.model());
    }

    private void validateNewCapture(Actor actor, FaceEvidence face, byte[] vector) {
        if (face.capturedAt().isAfter(clock.instant().plusSeconds(120))) {
            throw new BiometricFailure(INVALID_FACE_EVIDENCE);
        }
        if (!model.equals(face.modelVersion()) || vector.length != dimensions * Float.BYTES) {
            throw new BiometricFailure(FACE_MODEL_MISMATCH);
        }
        if (ledger.captureUsed(actor.tenantId(), actor.userId(), face.captureId())) {
            throw new BiometricFailure(CAPTURE_ALREADY_USED);
        }
    }

    private static void checkReceipt(Receipt receipt, UUID device, byte[] proof) {
        if (!receipt.deviceId().equals(device) || !MessageDigest.isEqual(receipt.proofDigest(), proof)) {
            throw new BiometricFailure(IDEMPOTENCY_CONFLICT);
        }
    }

    private void saveReceipt(Actor actor, Operation operation, UUID requestId, UUID device, FaceEvidence face,
                             byte[] proof, Profile profile) {
        ledger.saveReceipt(actor.tenantId(), actor.userId(), new Receipt(operation.name(), requestId, device,
                face.captureId(), proof, profile.id(), profile.model(), profile.enrolledAt()));
    }

    public record Enrollment(UUID faceProfileId, String status, String modelVersion, Instant enrolledAt) {}

    public record Status(UUID faceProfileId, String status, String modelVersion, Instant enrolledAt,
                         boolean reenrollmentApproved) {}
}
