package com.smartattendance.mobile.core.security;

import android.content.Context;
import android.util.Base64;

import androidx.security.crypto.MasterKey;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;

public final class QueueCipher {
    private QueueCipher() {}

    private static Cipher cipher(Context context, int mode, byte[] iv, String eventId)
            throws Exception {
        String alias = "attendance.queue.aes";
        new MasterKey.Builder(context, alias).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        if (mode == Cipher.ENCRYPT_MODE) cipher.init(mode, store.getKey(alias, null));
        else cipher.init(mode, store.getKey(alias, null), new GCMParameterSpec(128, iv));
        cipher.updateAAD(eventId.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    public static String seal(Context context, String eventId, String json) throws Exception {
        Cipher c = cipher(context, Cipher.ENCRYPT_MODE, null, eventId);
        byte[] data = c.doFinal(json.getBytes(StandardCharsets.UTF_8));
        return "gcm:"
                + Base64.encodeToString(
                        ByteBuffer.allocate(12 + data.length).put(c.getIV()).put(data).array(),
                        Base64.NO_WRAP);
    }

    public static String open(Context context, String eventId, String stored) throws Exception {
        if (!stored.startsWith("gcm:")) return stored;
        ByteBuffer buf = ByteBuffer.wrap(Base64.decode(stored.substring(4), Base64.DEFAULT));
        byte[] iv = new byte[12];
        buf.get(iv);
        Cipher c = cipher(context, Cipher.DECRYPT_MODE, iv, eventId);
        return new String(c.doFinal(buf.array(), 12, buf.remaining()), StandardCharsets.UTF_8);
    }
}
