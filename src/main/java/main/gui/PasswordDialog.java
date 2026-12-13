package main.gui;

import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import main.security.authz.Session;
import main.service.AuthService;
import main.utils.SecurityUtil;

public final class PasswordDialog {

    private PasswordDialog() {}

    public static void show(Component parent, Session session) {
        JPasswordField current = UITheme.passwordField();
        JPasswordField next = UITheme.passwordField();
        JPasswordField confirm = UITheme.passwordField();
        StrengthMeter meter = new StrengthMeter();
        meter.setPassword(new char[0], session.username());
        next.getDocument().addDocumentListener(new DocumentListener() {
            private void refresh() {
                meter.setPassword(next.getPassword(), session.username());
            }
            @Override public void insertUpdate(DocumentEvent e) { refresh(); }
            @Override public void removeUpdate(DocumentEvent e) { refresh(); }
            @Override public void changedUpdate(DocumentEvent e) { refresh(); }
        });

        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(4, 0, 4, 0);
        c.anchor = GridBagConstraints.WEST;
        addRow(panel, c, "Current password", current);
        addRow(panel, c, "New password", next);
        c.gridy++;
        panel.add(meter, c);
        addRow(panel, c, "Confirm new password", confirm);

        int choice = JOptionPane.showConfirmDialog(parent, panel, "Change password",
            JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        char[] oldPw = current.getPassword();
        char[] newPw = next.getPassword();
        char[] again = confirm.getPassword();
        try {
            if (choice != JOptionPane.OK_OPTION) return;
            if (!java.util.Arrays.equals(newPw, again)) {
                JOptionPane.showMessageDialog(parent, "Passwords do not match.",
                    "Change password", JOptionPane.WARNING_MESSAGE);
                return;
            }
            new AuthService().changePassword(session, oldPw, newPw);
            String extra = session.isTeacher()
                ? "\nYour signing key was re-encrypted under the new password."
                : "";
            JOptionPane.showMessageDialog(parent, "Password updated." + extra);
        } catch (RuntimeException ex) {
            ErrorDialog.show(parent, ex);
        } finally {
            SecurityUtil.wipe(oldPw);
            SecurityUtil.wipe(newPw);
            SecurityUtil.wipe(again);
        }
    }

    private static void addRow(JPanel panel, GridBagConstraints c, String label, JPasswordField field) {
        c.gridy++;
        JLabel l = new JLabel(label);
        l.setFont(UITheme.BODY_FONT);
        l.setForeground(UITheme.TEXT);
        panel.add(l, c);
        c.gridy++;
        field.setPreferredSize(new java.awt.Dimension(320, 40));
        panel.add(field, c);
    }
}
