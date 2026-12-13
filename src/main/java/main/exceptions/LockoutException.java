package main.exceptions;

/** The account is temporarily locked. The message stays generic; the timestamp drives the countdown. */
public class LockoutException extends AuthenticationException {

    public final long lockedUntil;

    public LockoutException(String message, long lockedUntil) {
        super(message);
        this.lockedUntil = lockedUntil;
    }
}
