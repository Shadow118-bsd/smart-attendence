package com.smartattendance.modules.payroll.internal.infrastructure;

import com.fasterxml.jackson.databind.ObjectMapper;
import javax.crypto.*;
import javax.crypto.spec.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

public final class Vault {
    private final ObjectMapper mapper;
    private final List<SecretKeySpec> keys;
    private final SecureRandom random=new SecureRandom();

    public Vault(ObjectMapper mapper,String encoded) {
        this.mapper=mapper.copy();
        keys=Arrays.stream(encoded.split(",",-1)).map(Vault::decode).toList();
    }
    private static SecretKeySpec decode(String encoded) {
        byte[] raw=Base64.getDecoder().decode(encoded.strip());
        try {
            if (raw.length!=32) throw new IllegalStateException("Payroll key unavailable");
            return new SecretKeySpec(raw,"AES");
        } finally { Arrays.fill(raw,(byte)0); }
    }
    public byte[] digest(Object value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(value));
        } catch (Exception e) { throw new IllegalStateException("Payroll fingerprint failed"); }
    }
    private Cipher cipher(int mode,SecretKeySpec key,String ref,byte[] iv) throws GeneralSecurityException {
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode,key,new GCMParameterSpec(128,iv));
        cipher.updateAAD(ref.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }
    public byte[] seal(String ref,Object value) {
        try {
            byte[] iv=new byte[12];
            random.nextBytes(iv);
            var body=cipher(Cipher.ENCRYPT_MODE,keys.get(0),ref,iv).doFinal(mapper.writeValueAsBytes(value));
            return java.nio.ByteBuffer.allocate(12+body.length).put(iv).put(body).array();
        } catch (GeneralSecurityException | java.io.IOException e) {
            throw new IllegalStateException("Payroll encryption failed");
        }
    }
    public <T> T open(String ref,byte[] bytes,Class<T> type) {
        // Preserve the original IV + ciphertext layout. Only an authenticated decryption is accepted.
        for (var key:keys) {
            try {
                var cipher=cipher(Cipher.DECRYPT_MODE,key,ref,Arrays.copyOf(bytes,12));
                return mapper.readValue(cipher.doFinal(bytes,12,bytes.length-12),type);
            } catch (AEADBadTagException previousKey) {
                continue;
            } catch (Exception e) { throw new IllegalStateException("Payroll data unavailable"); }
        }
        throw new IllegalStateException("Payroll data unavailable");
    }
}
