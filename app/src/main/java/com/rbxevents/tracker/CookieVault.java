package com.rbxevents.tracker;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Stores the .ROBLOSECURITY cookie encrypted with an AES-256-GCM key that lives in the
 * Android Keystore (hardware-backed where available) and never leaves it.
 */
public final class CookieVault {
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "rbx_cookie_key_v1";
    private static final String PREF = "rbx_vault";
    private static final String KEY = "c";

    private final SharedPreferences prefs;

    public CookieVault(Context ctx) {
        prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE);
        ks.load(null);
        if (!ks.containsAlias(ALIAS)) {
            KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
            g.init(new KeyGenParameterSpec.Builder(
                    ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build());
            return g.generateKey();
        }
        return (SecretKey) ks.getKey(ALIAS, null);
    }

    public synchronized void put(String cookie) {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(cookie.getBytes(StandardCharsets.UTF_8));
            String blob = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP);
            prefs.edit().putString(KEY, blob).apply();
        } catch (Exception e) {
            throw new RuntimeException("Could not encrypt cookie", e);
        }
    }

    /** @return the decrypted cookie, or null if none is stored / it cannot be decrypted. */
    public synchronized String get() {
        String blob = prefs.getString(KEY, null);
        if (blob == null) return null;
        try {
            String[] p = blob.split(":");
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(p[0], Base64.NO_WRAP)));
            return new String(c.doFinal(Base64.decode(p[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            clear(); // key invalidated or data corrupt: force a fresh login
            return null;
        }
    }

    public synchronized void clear() {
        prefs.edit().remove(KEY).apply();
    }
}
