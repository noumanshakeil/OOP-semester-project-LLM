package main.utils;

import java.util.Locale;
import java.util.Set;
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

    /**
     * Live hint for create-account and change-password. A failing
     * {@link #password} rule is reported as a requirement. Uppercase,
     * lowercase, a symbol, a longer length, a common password, and a
     * username embedded in the password are suggestions: the server still
     * accepts a password that only meets {@link #password}.
     */
    public static PasswordAssessment assessPassword(String password, String username) {
        if (password == null || password.isEmpty()) {
            return new PasswordAssessment(0, "Use 8–128 characters, with a letter and a digit.");
        }
        if (password.length() < 8) {
            return new PasswordAssessment(1, "Too short. Use at least 8 characters.");
        }
        if (password.length() > 128) {
            return new PasswordAssessment(1, "Too long. Use at most 128 characters.");
        }
        boolean letter = false, digit = false, upper = false, lower = false, symbol = false, control = false;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (Character.isISOControl(c)) control = true;
            else if (Character.isUpperCase(c)) { upper = true; letter = true; }
            else if (Character.isLowerCase(c)) { lower = true; letter = true; }
            else if (Character.isLetter(c)) letter = true;
            else if (Character.isDigit(c)) digit = true;
            else symbol = true;
        }
        if (control) return new PasswordAssessment(1, "Remove control characters.");
        if (!letter) return new PasswordAssessment(1, "Add a letter.");
        if (!digit) return new PasswordAssessment(1, "Add a digit.");
        if (username != null && !username.isBlank() && password.equalsIgnoreCase(username)) {
            return new PasswordAssessment(1, "Don't use your username as the password.");
        }
        String lowerPassword = password.toLowerCase(Locale.ROOT);
        if (COMMON.contains(lowerPassword)) {
            return new PasswordAssessment(2, "Accepted, but this password is too common.");
        }
        if (username != null && username.length() >= 3
                && lowerPassword.contains(username.toLowerCase(Locale.ROOT))) {
            return new PasswordAssessment(2, "Accepted, but it contains your username.");
        }
        if (!upper) return new PasswordAssessment(3, "Accepted. Add an uppercase letter to make it stronger.");
        if (!lower) return new PasswordAssessment(3, "Accepted. Add a lowercase letter to make it stronger.");
        if (!symbol) return new PasswordAssessment(3, "Accepted. Add a symbol to make it stronger.");
        if (password.length() < 12) return new PasswordAssessment(3, "Accepted. A longer password is stronger.");
        return new PasswordAssessment(4, "Strong password.");
    }

    public record PasswordAssessment(int score, String hint) {}

    private static final Set<String> COMMON = Set.of(
        "password", "password1", "password123", "qwerty123", "letmein1",
        "welcome1", "admin123", "iloveyou1", "abc12345", "changeme1"
    );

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
