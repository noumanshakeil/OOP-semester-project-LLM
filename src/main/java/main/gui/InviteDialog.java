package main.gui;

import java.awt.Component;
import javax.swing.JOptionPane;
import main.security.authz.Session;
import main.security.crypto.AppKeyStore;
import main.service.AuthService;

/** Shows this install's teacher invite. Regeneration is written to the audit chain. */
public final class InviteDialog {

    private InviteDialog() {}

    public static void show(Component parent, Session session) {
        String code = AppKeyStore.currentInvite();
        int choice = JOptionPane.showOptionDialog(parent,
            "Teacher invite code for this computer:\n\n" + code
                + "\n\nIt is stored only in the local data folder. Replacing it does not change existing accounts.",
            "Teacher invite",
            JOptionPane.DEFAULT_OPTION,
            JOptionPane.INFORMATION_MESSAGE,
            null,
            new Object[] {"Close", "Replace code"},
            "Close");
        if (choice != 1) return;
        int confirm = JOptionPane.showConfirmDialog(parent,
            "Replace the invite code? New teacher sign-ups will need the new code.",
            "Replace invite",
            JOptionPane.OK_CANCEL_OPTION);
        if (confirm != JOptionPane.OK_OPTION) return;
        try {
            String next = new AuthService().regenerateInvite(session);
            JOptionPane.showMessageDialog(parent,
                "New teacher invite code:\n\n" + next + "\n\nThe change is in the audit log.");
        } catch (RuntimeException ex) {
            ErrorDialog.show(parent, ex);
        }
    }
}
