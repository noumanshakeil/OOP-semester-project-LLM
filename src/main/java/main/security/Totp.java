package main.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import main.utils.SecurityUtil;

/** RFC 6238 TOTP: 6 digits, 30-second step, HMAC-SHA1, one step of clock skew. */
public final class Totp {

    private static final char[] BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();

    private Totp() {}

    public static byte[] randomSecret() {
        return SecurityUtil.randomBytes(20);
    }

    public static String base32(byte[] data) {
        StringBuilder out = new StringBuilder();
        int buffer = 0;
        int bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                out.append(BASE32[(buffer >> (bits - 5)) & 31]);
                bits -= 5;
            }
        }
        if (bits > 0) out.append(BASE32[(buffer << (5 - bits)) & 31]);
        return out.toString();
    }

    public static String code(byte[] secret, long timeMillis) {
        long counter = timeMillis / 1000L / 30L;
        try {
            byte[] msg = new byte[8];
            long c = counter;
            for (int i = 7; i >= 0; i--) {
                msg[i] = (byte) (c & 0xff);
                c >>>= 8;
            }
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret, "HmacSHA1"));
            byte[] hash = mac.doFinal(msg);
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ((hash[offset] & 0x7f) << 24)
                | ((hash[offset + 1] & 0xff) << 16)
                | ((hash[offset + 2] & 0xff) << 8)
                | (hash[offset + 3] & 0xff);
            return String.format("%06d", binary % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA1 is required.", e);
        }
    }

    public static boolean verify(byte[] secret, String offered, long timeMillis) {
        if (secret == null || offered == null) return false;
        String digits = offered.trim().replace(" ", "");
        if (!digits.matches("\\d{6}")) return false;
        byte[] given = digits.getBytes(StandardCharsets.US_ASCII);
        for (int window = -1; window <= 1; window++) {
            byte[] expect = code(secret, timeMillis + window * 30_000L).getBytes(StandardCharsets.US_ASCII);
            if (java.security.MessageDigest.isEqual(expect, given)) return true;
        }
        return false;
    }

    public static String uri(String username, byte[] secret) {
        String name = username == null ? "teacher" : username;
        return "otpauth://totp/QuizSecureX:" + name
            + "?secret=" + base32(secret)
            + "&issuer=QuizSecureX&algorithm=SHA1&digits=6&period=30";
    }
}
