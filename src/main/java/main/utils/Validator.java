package main.utils;

import main.exceptions.InvalidInputException;

/**
 * Length, type, and character-class checks for every value that crosses
 * the service boundary. Messages are written for the UI.
 */
public final class Validator {

    public static final int MAX_ANSWER = 5_000;
    public static final int MAX_QUESTION = 2_000;
    public static final int MAX_OPTION = 300;
    public static final int MIN_TIME_LIMIT = 30;
    public static final int MAX_TIME_LIMIT = 7_200;

    private Validator() {}

    public static void username(String username) {
        if (username == null || !username.matches("[A-Za-z0-9_.]{3,32}")) {
            throw new InvalidInputException(
                "Username must be 3–32 characters and use only letters, digits, dots, and underscores.");
        }
    }

    public static void password(String password, String username) {
        if (password == null || password.length() < 8 || password.length() > 128) {
            throw new InvalidInputException(
                "Password must be 8–128 characters and include at least one letter and one digit.");
        }
        boolean letter = false, digit = false, control = false;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (Character.isLetter(c)) letter = true;
            else if (Character.isDigit(c)) digit = true;
            else if (Character.isISOControl(c)) control = true;
        }
        if (!letter || !digit || control) {
            throw new InvalidInputException(
                "Password must be 8–128 characters and include at least one letter and one digit.");
        }
        if (username != null && password.equalsIgnoreCase(username)) {
            throw new InvalidInputException("Password must not match the username.");
        }
    }

    public static void role(String role) {
        if (role == null || !(role.equals("STUDENT") || role.equals("TEACHER"))) {
            throw new InvalidInputException("Role must be STUDENT or TEACHER.");
        }
    }

    public static String title(String value, String label, int max) {
        String v = cleanLine(value, label, 1, max);
        return v;
    }

    public static String className(String value) {
        return cleanLine(value, "Class name", 1, 80);
    }

    public static String questionText(String value) {
        return cleanLine(value, "Question", 1, MAX_QUESTION);
    }

    public static String optionText(String value) {
        return cleanLine(value, "Option", 1, MAX_OPTION);
    }

    public static String answer(String value) {
        if (value == null) return "";
        if (value.length() > MAX_ANSWER) {
            throw new InvalidInputException("Answer is too long (maximum " + MAX_ANSWER + " characters).");
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != '\n' && c != '\r' && c != '\t' && Character.isISOControl(c)) {
                throw new InvalidInputException("Answer contains characters that are not allowed.");
            }
        }
        return value.trim();
    }

    public static int marks(int marks) {
        if (marks < 1 || marks > 100) {
            throw new InvalidInputException("Marks must be between 1 and 100.");
        }
        return marks;
    }

    public static int awarded(int awarded, int max) {
        if (awarded < 0 || awarded > max) {
            throw new InvalidInputException("Marks must be between 0 and " + max + ".");
        }
        return awarded;
    }

    public static int timeLimit(int seconds) {
        if (seconds < MIN_TIME_LIMIT || seconds > MAX_TIME_LIMIT) {
            throw new InvalidInputException(
                "Time limit must be between " + MIN_TIME_LIMIT + " and " + MAX_TIME_LIMIT + " seconds.");
        }
        return seconds;
    }

    private static String cleanLine(String value, String label, int min, int max) {
        if (value == null) {
            throw new InvalidInputException(label + " is required.");
        }
        String v = value.trim();
        if (v.length() < min || v.length() > max) {
            throw new InvalidInputException(label + " must be " + min + "–" + max + " characters.");
        }
        for (int i = 0; i < v.length(); i++) {
            if (Character.isISOControl(v.charAt(i))) {
                throw new InvalidInputException(label + " contains characters that are not allowed.");
            }
        }
        return v;
    }
}
