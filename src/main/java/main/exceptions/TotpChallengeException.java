package main.exceptions;

/** Password was accepted and this teacher has an authenticator enrolled. */
public class TotpChallengeException extends RuntimeException {
    public TotpChallengeException() {
        super("Enter the code from your authenticator.");
    }
}
