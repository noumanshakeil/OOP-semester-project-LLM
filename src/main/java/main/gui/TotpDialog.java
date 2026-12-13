package main.gui;

import java.awt.Component;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JTextField;
import main.security.Totp;
import main.security.TotpStore;
import main.security.authz.Session;
import main.service.AuthService;
import main.utils.SecurityUtil;

/**
 * Optional authenticator for a teacher. The demo teacher is left without one.
 * Enrolment shows the manual key and the otpauth URI. The secret is encrypted
 * only after a correct code is entered.
 */
public final class TotpDialog {

    private TotpDialog() {}

    public static void show(Component parent, Session session) {
        if (TotpStore.enabled(session.userId())) {
            int off = JOptionPane.showConfirmDialog(parent,
                "An authenticator is already turned on for this account.\nTurn it off?",
                "Two-factor",
                JOptionPane.OK_CANCEL_OPTION);
            if (off != JOptionPane.OK_OPTION) return;
            JPasswordFieldBox box = JPasswordFieldBox.ask(parent);
            if (box == null) return;
            try {
                new AuthService().disableTotp(session, box.password);
                JOptionPane.showMessageDialog(parent, "Authenticator turned off. The change is in the audit log.");
            } catch (RuntimeException ex) {
                ErrorDialog.show(parent, ex);
            }
            return;
        }
        byte[] secret = Totp.randomSecret();
        try {
            String key = Totp.base32(secret);
            String grouped = group(key);
            JTextField code = new JTextField();
            Object[] msg = {
                new JLabel("<html>Add this key to an authenticator app, then enter a code.<br>"
                    + "Manual key:<br><b>" + grouped + "</b><br><br>"
                    + "URI, if the app accepts one:<br>" + Totp.uri(session.username(), secret) + "</html>"),
                code
            };
            int ok = JOptionPane.showConfirmDialog(parent, msg, "Turn on two-factor",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (ok != JOptionPane.OK_OPTION) return;
            new AuthService().enrolTotp(session, secret, code.getText());
            JOptionPane.showMessageDialog(parent, "Authenticator turned on. The change is in the audit log.");
        } catch (RuntimeException ex) {
            ErrorDialog.show(parent, ex);
        } finally {
            java.util.Arrays.fill(secret, (byte) 0);
        }
    }

    private static String group(String key) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < key.length(); i++) {
            if (i > 0 && i % 4 == 0) sb.append(' ');
            sb.append(key.charAt(i));
        }
        return sb.toString();
    }

    /** Keeps the password field local so the dialog does not leak a Swing type into the service. */
    private static final class JPasswordFieldBox {
        final char[] password;
        private JPasswordFieldBox(char[] password) { this.password = password; }
        static JPasswordFieldBox ask(Component parent) {
            javax.swing.JPasswordField field = new javax.swing.JPasswordField();
            int ok = JOptionPane.showConfirmDialog(parent,
                new Object[] {"Current password", field},
                "Confirm password",
                JOptionPane.OK_CANCEL_OPTION);
            if (ok != JOptionPane.OK_OPTION) {
                SecurityUtil.wipe(field.getPassword());
                return null;
            }
            return new JPasswordFieldBox(field.getPassword());
        }
    }
}
