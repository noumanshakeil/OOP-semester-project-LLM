package main.security.auth;

import java.security.SecureRandom;

/**
 * Suggests a password the sign-up form can show and copy.
 * {@link SecureRandom} only. The result always satisfies
 * {@link main.utils.Validator#password}.
 */
public final class PasswordGenerator {

    public static final int LENGTH = 16;

    /** No O. */
    public static final String UPPER = "ABCDEFGHIJKLMNPQRSTUVWXYZ";
    /** No l. */
    public static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    /** No 0 or 1. */
    public static final String DIGITS = "23456789";
    public static final String SYMBOLS = "!@#$%^&*-_=+?";

    private static final String ALL = UPPER + LOWER + DIGITS + SYMBOLS;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordGenerator() {}

    public static char[] generate() {
        char[] out = new char[LENGTH];
        out[0] = pick(UPPER);
        out[1] = pick(LOWER);
        out[2] = pick(DIGITS);
        out[3] = pick(SYMBOLS);
        for (int i = 4; i < LENGTH; i++) out[i] = pick(ALL);
        for (int i = LENGTH - 1; i > 0; i--) {
            int j = RANDOM.nextInt(i + 1);
            char tmp = out[i];
            out[i] = out[j];
            out[j] = tmp;
        }
        return out;
    }

    private static char pick(String pool) {
        return pool.charAt(RANDOM.nextInt(pool.length()));
    }
}
