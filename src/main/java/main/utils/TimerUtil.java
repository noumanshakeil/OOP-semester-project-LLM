package main.utils;

/**
 * Service-side exam clock. The Swing countdown is only a display;
 * {@link #expiryMillis} is what submit is checked against.
 */
public final class TimerUtil {

    /** Extra seconds so the on-screen "time is up" path can still submit. */
    public static final int GRACE_SECONDS = 20;

    private TimerUtil() {}

    public static long expiryMillis(long startedAtMillis, int limitSeconds) {
        return startedAtMillis + (limitSeconds + GRACE_SECONDS) * 1000L;
    }

    public static boolean expired(long expiresAtMillis, long nowMillis) {
        return nowMillis > expiresAtMillis;
    }

    public static int remainingSeconds(long expiresAtMillis, long nowMillis) {
        long ms = expiresAtMillis - nowMillis - GRACE_SECONDS * 1000L;
        if (ms <= 0) return 0;
        return (int) Math.min(Integer.MAX_VALUE, (ms + 999) / 1000);
    }
}
