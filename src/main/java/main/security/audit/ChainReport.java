package main.security.audit;

public final class ChainReport {
    public final boolean ok;
    public final int entries;
    public final int anchorCount;
    public final Integer firstBadSeq;
    public final String reason;
    public final String headFingerprint;

    public ChainReport(boolean ok, int entries, int anchorCount,
                       Integer firstBadSeq, String reason, String headFingerprint) {
        this.ok = ok;
        this.entries = entries;
        this.anchorCount = anchorCount;
        this.firstBadSeq = firstBadSeq;
        this.reason = reason;
        this.headFingerprint = headFingerprint;
    }

    public static ChainReport good(int entries, String head) {
        return new ChainReport(true, entries, entries, null, "Chain and anchor match.", head);
    }

    public static ChainReport bad(int entries, int anchorCount, int seq, String reason, String head) {
        return new ChainReport(false, entries, anchorCount, seq, reason, head);
    }

    @Override public String toString() {
        if (ok) {
            return "OK  entries=" + entries + "  head=" + headFingerprint;
        }
        return "BROKEN  firstBadSeq=" + firstBadSeq
            + "  entries=" + entries + "  anchor=" + anchorCount
            + "  reason=" + reason;
    }
}
