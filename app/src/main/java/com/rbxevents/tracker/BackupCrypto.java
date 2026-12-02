package com.rbxevents.tracker;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Passphrase-based backup encryption: PBKDF2-HMAC-SHA256 (210k iterations) -> AES-256-GCM.
 * The Android Keystore key can't be used here because it is destroyed when the app is uninstalled,
 * which is exactly when a backup is needed. File layout: MAGIC | salt(16) | iv(12) | ciphertext+tag.
 */
public final class BackupCrypto {
    private static final byte[] MAGIC = "RBXEVT1".getBytes(StandardCharsets.US_ASCII);
    private static final int SALT = 16, IV = 12, ITER = 210_000;

    private BackupCrypto() {}

    private static SecretKeySpec key(char[] pass, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(pass, salt, ITER, 256);
        try {
            byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return new SecretKeySpec(k, "AES");
        } finally {
            spec.clearPassword();
        }
    }

    public static byte[] encrypt(byte[] plain, char[] pass) throws GeneralSecurityException {
        SecureRandom rnd = new SecureRandom();
        byte[] salt = new byte[SALT], iv = new byte[IV];
        rnd.nextBytes(salt);
        rnd.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key(pass, salt), new GCMParameterSpec(128, iv));
        c.updateAAD(MAGIC);
        byte[] ct = c.doFinal(plain);
        byte[] out = new byte[MAGIC.length + SALT + IV + ct.length];
        System.arraycopy(MAGIC, 0, out, 0, MAGIC.length);
        System.arraycopy(salt, 0, out, MAGIC.length, SALT);
        System.arraycopy(iv, 0, out, MAGIC.length + SALT, IV);
        System.arraycopy(ct, 0, out, MAGIC.length + SALT + IV, ct.length);
        return out;
    }

    public static byte[] decrypt(byte[] blob, char[] pass) throws IOException {
        if (blob.length < MAGIC.length + SALT + IV + 16 || !Arrays.equals(Arrays.copyOf(blob, MAGIC.length), MAGIC)) {
            throw new IOException("Not an Event Tracker backup file");
        }
        try {
            byte[] salt = Arrays.copyOfRange(blob, MAGIC.length, MAGIC.length + SALT);
            byte[] iv = Arrays.copyOfRange(blob, MAGIC.length + SALT, MAGIC.length + SALT + IV);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(pass, salt), new GCMParameterSpec(128, iv));
            c.updateAAD(MAGIC);
            return c.doFinal(blob, MAGIC.length + SALT + IV, blob.length - MAGIC.length - SALT - IV);
        } catch (GeneralSecurityException e) {
            throw new IOException("Wrong passphrase or damaged backup");
        }
    }
}
