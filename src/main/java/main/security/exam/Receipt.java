package main.security.exam;

/** Short verifiable receipt shown after submit. */
public final class Receipt {
    public final int attemptId;
    public final int score;
    public final int totalMarks;
    public final int pendingMarks;
    public final int violations;
    public final String signatureFingerprint;
    public final String chainFingerprint;

    public Receipt(int attemptId, int score, int totalMarks, int pendingMarks, int violations,
                   String signatureFingerprint, String chainFingerprint) {
        this.attemptId = attemptId;
        this.score = score;
        this.totalMarks = totalMarks;
        this.pendingMarks = pendingMarks;
        this.violations = violations;
        this.signatureFingerprint = signatureFingerprint;
        this.chainFingerprint = chainFingerprint;
    }

    public boolean hasPending() { return pendingMarks > 0; }

    public double percentage() {
        if (totalMarks <= 0) return 0;
        return score * 100.0 / totalMarks;
    }
}
