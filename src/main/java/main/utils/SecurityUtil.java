package main.utils;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

/**
 * Shared cryptographic helpers. Every secret, token, and IV in the app
 * comes from this {@link SecureRandom}, and every MAC comparison goes
 * through {@link MessageDigest#isEqual}.
 */
public final class SecurityUtil {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private SecurityUtil() {}

    public static byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    /** Constant-time equality. Null is equal only to null. */
    public static boolean equal(byte[] a, byte[] b) {
        if (a == null || b == null) {
            return a == b;
        }
        return MessageDigest.isEqual(a, b);
    }

    public static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data == null ? new byte[0] : data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required", e);
        }
    }

    public static String hex(byte[] data) {
        if (data == null) return "";
        char[] out = new char[data.length * 2];
        for (int i = 0; i < data.length; i++) {
            int v = data[i] & 0xff;
            out[i * 2] = HEX[v >>> 4];
            out[i * 2 + 1] = HEX[v & 0x0f];
        }
        return new String(out);
    }

    /** Short display form: first 8 bytes, hex. */
    public static String fingerprint(byte[] data) {
        if (data == null || data.length == 0) return "—";
        int n = Math.min(8, data.length);
        byte[] head = new byte[n];
        System.arraycopy(data, 0, head, 0, n);
        return hex(head);
    }

    public static void wipe(char[] chars) {
        if (chars != null) java.util.Arrays.fill(chars, '\0');
    }
}
