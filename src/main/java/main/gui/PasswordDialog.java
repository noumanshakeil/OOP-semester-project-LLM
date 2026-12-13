package main.gui;

import java.awt.Component;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPasswordField;
import main.security.authz.Session;
import main.service.AuthService;
import main.utils.SecurityUtil;

public final class PasswordDialog {

    private PasswordDialog() {}

    public static void show(Component parent, Session session) {
        JPasswordField current = new JPasswordField();
        JPasswordField next = new JPasswordField();
        Object[] msg = {
            new JLabel("Current password"), current,
            new JLabel("New password"), next
        };
        int choice = JOptionPane.showConfirmDialog(parent, msg, "Change password",
            JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            SecurityUtil.wipe(current.getPassword());
            SecurityUtil.wipe(next.getPassword());
            return;
        }
        char[] oldPw = current.getPassword();
        char[] newPw = next.getPassword();
        try {
            new AuthService().changePassword(session, oldPw, newPw);
            String extra = session.isTeacher()
                ? "\nYour signing key was re-encrypted under the new password."
                : "";
            JOptionPane.showMessageDialog(parent, "Password updated." + extra);
        } catch (RuntimeException ex) {
            ErrorDialog.show(parent, ex);
        }
    }
}
