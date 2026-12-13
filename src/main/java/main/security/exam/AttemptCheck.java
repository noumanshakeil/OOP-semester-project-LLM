package main.security.exam;

public final class AttemptCheck {
    public final int attemptId;
    public final boolean valid;
    public final String signerType;
    public final String detail;
    public final String fingerprint;

    public AttemptCheck(int attemptId, boolean valid, String signerType, String detail, String fingerprint) {
        this.attemptId = attemptId;
        this.valid = valid;
        this.signerType = signerType == null ? "" : signerType;
        this.detail = detail;
        this.fingerprint = fingerprint == null ? "—" : fingerprint;
    }
}
