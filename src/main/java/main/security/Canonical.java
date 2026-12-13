package main.security;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Length-prefixed canonical encoding used by the audit chain, result
 * signatures, and AES-GCM additional authenticated data.
 * <p>
 * Integers are big-endian. Strings and byte strings are prefixed with a
 * 4-byte length so field boundaries cannot be slid by moving a character
 * from one field into the next.
 */
public final class Canonical {

    private byte[] buf = new byte[64];
    private int len;

    public Canonical putInt(int v) {
        ensure(4);
        buf[len++] = (byte) (v >>> 24);
        buf[len++] = (byte) (v >>> 16);
        buf[len++] = (byte) (v >>> 8);
        buf[len++] = (byte) v;
        return this;
    }

    public Canonical putLong(long v) {
        ensure(8);
        for (int i = 7; i >= 0; i--) {
            buf[len++] = (byte) (v >>> (i * 8));
        }
        return this;
    }

    public Canonical putString(String s) {
        byte[] raw = s == null ? new byte[0] : s.getBytes(StandardCharsets.UTF_8);
        return putBytes(raw);
    }

    public Canonical putBytes(byte[] raw) {
        if (raw == null) raw = new byte[0];
        putInt(raw.length);
        ensure(raw.length);
        System.arraycopy(raw, 0, buf, len, raw.length);
        len += raw.length;
        return this;
    }

    public byte[] toByteArray() {
        return Arrays.copyOf(buf, len);
    }

    private void ensure(int extra) {
        if (len + extra <= buf.length) return;
        buf = Arrays.copyOf(buf, Math.max(buf.length * 2, len + extra));
    }
}
