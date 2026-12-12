package com.smartattendance.modules.biometrics.internal.application;

import com.smartattendance.modules.biometrics.contracts.BiometricFailure;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort.Actor;
import com.smartattendance.modules.biometrics.contracts.FaceEvidence;

import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import static com.smartattendance.modules.biometrics.contracts.BiometricFailure.Code.INVALID_FACE_EVIDENCE;

final class CaptureSignature {
    private static final ECParameterSpec P256 = p256();

    private CaptureSignature() {}

    static byte[] verify(ECPublicKey key, Actor actor, UUID device, String operation, UUID requestId,
                         FaceEvidence face, byte[] vector) {
        byte[] message = String.join("\n", "smartattendance-face-v1", actor.tenantId().toString(),
                actor.userId().toString(), device.toString(), operation, requestId.toString(),
                face.captureId().toString(), Long.toString(face.capturedAt().toEpochMilli()),
                face.modelVersion(), face.livenessPassed().toString(), face.maxAbsPoseDegrees().toString(),
                HexFormat.of().formatHex(sha256(vector))).getBytes(StandardCharsets.UTF_8);
        ECParameterSpec params = key.getParams();
        if (params == null || !params.getCurve().equals(P256.getCurve())
                || !params.getGenerator().equals(P256.getGenerator()) || !params.getOrder().equals(P256.getOrder())
                || params.getCofactor() != P256.getCofactor()) {
            throw new BiometricFailure(INVALID_FACE_EVIDENCE);
        }
        try {
            byte[] der = Base64.getUrlDecoder().decode(face.signature());
            Signature verifier = Signature.getInstance("SHA256withECDSA");
            verifier.initVerify(key);
            verifier.update(message);
            if (!verifier.verify(der)) {
                throw new BiometricFailure(INVALID_FACE_EVIDENCE);
            }
            // Digest the signature only, so receipts do not retain embedding hashes.
            return sha256(der);
        } catch (GeneralSecurityException | IllegalArgumentException ignored) {
            throw new BiometricFailure(INVALID_FACE_EVIDENCE);
        }
    }

    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (GeneralSecurityException unavailable) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }

    private static ECParameterSpec p256() {
        try {
            AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
            parameters.init(new ECGenParameterSpec("secp256r1"));
            return parameters.getParameterSpec(ECParameterSpec.class);
        } catch (GeneralSecurityException unavailable) {
            throw new IllegalStateException("P-256 unavailable");
        }
    }
}
