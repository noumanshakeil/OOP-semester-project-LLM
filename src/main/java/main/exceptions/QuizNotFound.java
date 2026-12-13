package main.exceptions;

public class QuizNotFound extends RuntimeException {
    public QuizNotFound(String message) {
        super(message);
    }
}
