package main.exceptions;

/** Rejected user input. The message is safe to show in the UI. */
public class InvalidInputException extends RuntimeException {
    public InvalidInputException(String message) {
        super(message);
    }
}
