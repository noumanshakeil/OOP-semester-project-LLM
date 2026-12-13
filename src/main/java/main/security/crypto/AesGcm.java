package main.security.crypto;

import java.security.GeneralSecurityException;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import main.exceptions.IntegrityException;
import main.utils.SecurityUtil;

/** AES-256-GCM. Output is {@code IV (12 bytes) || ciphertext+tag}. */
public final class AesGcm {

    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;

    private AesGcm() {}

    public static SecretKey randomKey() {
        return new SecretKeySpec(SecurityUtil.randomBytes(32), "AES");
    }

    public static byte[] encrypt(SecretKey key, byte[] plaintext, byte[] aad) {
        try {
            byte[] iv = SecurityUtil.randomBytes(IV_LEN);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            if (aad != null) cipher.updateAAD(aad);
            byte[] ct = cipher.doFinal(plaintext == null ? new byte[0] : plaintext);
            byte[] out = new byte[IV_LEN + ct.length];
            System.arraycopy(iv, 0, out, 0, IV_LEN);
            System.arraycopy(ct, 0, out, IV_LEN, ct.length);
            return out;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM encryption failed.", e);
        }
    }

    public static byte[] decrypt(SecretKey key, byte[] packed, byte[] aad) {
        if (packed == null || packed.length < IV_LEN + 16) {
            throw new IntegrityException("Stored data failed an integrity check.");
        }
        try {
            byte[] iv = new byte[IV_LEN];
            System.arraycopy(packed, 0, iv, 0, IV_LEN);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            if (aad != null) cipher.updateAAD(aad);
            return cipher.doFinal(packed, IV_LEN, packed.length - IV_LEN);
        } catch (GeneralSecurityException e) {
            throw new IntegrityException("Stored data failed an integrity check.", e);
        }
    }
}
