package main.gui;

import java.awt.Component;
import javax.swing.JOptionPane;
import main.exceptions.AuthenticationException;
import main.exceptions.AuthorizationException;
import main.exceptions.IntegrityException;
import main.exceptions.InvalidInputException;
import main.exceptions.QuizNotFound;

/** Shows a safe message. Unexpected failures are logged, not pasted into the dialog. */
public final class ErrorDialog {

    private ErrorDialog() {}

    public static void show(Component parent, Throwable ex) {
        JOptionPane.showMessageDialog(parent, safeText(ex), "QuizSecureX",
            JOptionPane.WARNING_MESSAGE);
    }

    public static String safeText(Throwable ex) {
        if (ex instanceof InvalidInputException
                || ex instanceof AuthenticationException
                || ex instanceof AuthorizationException
                || ex instanceof IntegrityException
                || ex instanceof QuizNotFound) {
            return ex.getMessage();
        }
        ex.printStackTrace(System.err);
        return "Something went wrong. Please try again.";
    }
}
