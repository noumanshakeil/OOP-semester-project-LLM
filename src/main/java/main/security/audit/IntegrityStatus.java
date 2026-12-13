package main.security.audit;

/** Last startup (or manual) verification, for the teacher dashboard. */
public final class IntegrityStatus {
    private static volatile ChainReport last = ChainReport.good(0, "—");

    private IntegrityStatus() {}

    public static void remember(ChainReport report) {
        if (report != null) last = report;
    }

    public static ChainReport last() {
        return last;
    }
}
