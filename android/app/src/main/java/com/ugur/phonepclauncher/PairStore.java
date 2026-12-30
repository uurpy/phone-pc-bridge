package com.ugur.phonepclauncher;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.security.KeyStore;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

final class PairStore {
    private static final String ALIAS = "bridge-pair-v2";
    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }

    static void save(SharedPreferences prefs, SecurePc pc) throws Exception {
        JSONObject obj = new JSONObject().put("host", pc.host).put("port", pc.port)
                .put("pin", pc.pin).put("token", pc.credential);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] encrypted = cipher.doFinal(obj.toString().getBytes(StandardCharsets.UTF_8));
        String data = Base64.getEncoder().encodeToString(cipher.getIV()) + "."
                + Base64.getEncoder().encodeToString(encrypted);
        if (!prefs.edit().clear().putString(ALIAS, data).commit()) throw new java.io.IOException();
    }

    static SecurePc load(SharedPreferences prefs) throws Exception {
        String record = prefs.getString(ALIAS, null);
        if (record == null) return null;
        String[] parts = record.split("\\.");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.getDecoder().decode(parts[0])));
        JSONObject obj = new JSONObject(new String(cipher.doFinal(Base64.getDecoder().decode(parts[1])), StandardCharsets.UTF_8));
        return new SecurePc(obj.getString("host"), obj.getInt("port"), obj.getString("pin"), obj.getString("token"));
    }
}
