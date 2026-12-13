package main.exceptions;

public class DatabaseException extends RuntimeException {
    public DatabaseException(String message) {
        super(message);
    }

    public DatabaseException(String message, Throwable cause) {
        super(message, cause);
    }

    /** Log the driver detail and return a message that is safe for a dialog. */
    public static DatabaseException safe(String operation, Exception cause) {
        System.err.println("[DB] " + operation + ": " + cause.getMessage());
        return new DatabaseException(
            "Something went wrong while accessing saved data. Please try again.", cause);
    }
}
