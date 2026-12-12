package com.smartattendance.mobile.core.evidence;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import com.smartattendance.mobile.core.security.SecureSessionManager;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.util.*;

public final class SignedFace {
    public String captureId, capturedAt, modelVersion, signature;
    public List<Float> embedding;
    public boolean livenessPassed;
    public int maxAbsPoseDegrees;
    private static final int FLAGS = Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP;

    private static synchronized KeyStore.PrivateKeyEntry entry(String device)
            throws GeneralSecurityException, java.io.IOException {
        String alias = "sa.face." + device;
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(alias)) {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("EC", "AndroidKeyStore");
            gen.initialize(
                    new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                            .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                            .setDigests(KeyProperties.DIGEST_SHA256)
                            .build());
            gen.generateKeyPair();
        }
        return (KeyStore.PrivateKeyEntry) store.getEntry(alias, null);
    }

    public static String publicKey(String device) throws Exception {
        return Base64.encodeToString(
                entry(device).getCertificate().getPublicKey().getEncoded(), FLAGS);
    }

    public static SignedFace sign(
            SecureSessionManager sm,
            String operation,
            String requestId,
            FaceBiometricService.FaceAnalysisResult sample)
            throws Exception {
        if (!sample.livenessPassed || sample.embeddingVector == null)
            throw new GeneralSecurityException();
        SignedFace face = new SignedFace();
        face.captureId = UUID.randomUUID().toString();
        face.modelVersion = SFaceEncoder.VERSION;
        face.capturedAt = sample.capturedAt.toString();
        face.embedding = sample.embeddingVector;
        face.maxAbsPoseDegrees = sample.maxAbsPoseDegrees;
        face.livenessPassed = true;
        String device = sm.getOrCreateDeviceId();
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(entry(device).getPrivateKey());
        signer.update(face.canonical(sm.tenantId(), sm.subjectId(), device, operation, requestId));
        face.signature = Base64.encodeToString(signer.sign(), FLAGS);
        return face;
    }

    byte[] canonical(String tenant, String user, String device, String operation, String requestId)
            throws GeneralSecurityException {
        ByteBuffer bytes = ByteBuffer.allocate(embedding.size() * 4);
        for (float value : embedding) bytes.putFloat(value);
        StringBuilder hex = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes.array()))
            hex.append(String.format(Locale.ROOT, "%02x", b));
        String canonical =
                String.join(
                        "\n",
                        "smartattendance-face-v1",
                        tenant,
                        user,
                        device,
                        operation,
                        requestId,
                        captureId,
                        Long.toString(java.time.Instant.parse(capturedAt).toEpochMilli()),
                        modelVersion,
                        "true",
                        Integer.toString(maxAbsPoseDegrees),
                        hex.toString());
        return canonical.getBytes(StandardCharsets.UTF_8);
    }
}
