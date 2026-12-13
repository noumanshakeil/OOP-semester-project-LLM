package main.exceptions;

/** A stored record failed an authenticity check. The message is safe to show. */
public class IntegrityException extends RuntimeException {
    public IntegrityException(String message) {
        super(message);
    }

    public IntegrityException(String message, Throwable cause) {
        super(message, cause);
    }
}
