package com.smartattendance.m3;

import com.smartattendance.modules.biometrics.contracts.FaceEvidence;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/** Build the client message independently of the server verifier (API_CONTRACTS, FaceEvidence). */
record SignedFaceFixture(UUID tenant, UUID user, UUID device, KeyPair key) {
    static KeyPair signingKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }

    FaceEvidence sign(String operation, UUID request, Instant captured, UUID capture,
                      String model, List<Float> values, int pose) throws Exception {
        var buffer = ByteBuffer.allocate(values.size() * Float.BYTES);
        values.forEach(buffer::putFloat);
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(buffer.array()));
        String body = String.join("\n", "smartattendance-face-v1", tenant.toString(), user.toString(),
                device.toString(), operation, request.toString(), capture.toString(),
                Long.toString(captured.toEpochMilli()), model, "true", Integer.toString(pose), hash);
        Signature signature = Signature.getInstance("SHA256withECDSA");
        signature.initSign(key.getPrivate());
        signature.update(body.getBytes(StandardCharsets.UTF_8));
        return new FaceEvidence(capture, captured, model, values, true, pose,
                Base64.getUrlEncoder().withoutPadding().encodeToString(signature.sign()));
    }
}
