package main.security.auth;

/** Five failures lock the account. Further failures double the delay, capped at 15 minutes. */
public final class LockoutPolicy {

    public static final int THRESHOLD = 5;
    public static final long BASE_MILLIS = 30_000L;
    public static final long CAP_MILLIS = 15L * 60L * 1000L;

    private LockoutPolicy() {}

    public static long delayMillis(int failures) {
        int exp = Math.max(0, failures - THRESHOLD);
        int shift = Math.min(exp, 8);
        long delay = BASE_MILLIS << shift;
        return Math.min(delay, CAP_MILLIS);
    }
}
