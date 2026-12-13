package main.app;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import main.db.DatabaseManager;
import main.gui.LoginFrame;
import main.gui.UITheme;
import main.security.Honeypot;
import main.security.crypto.AppKeyStore;
import main.security.audit.AuditEventType;
import main.security.audit.AuditLog;
import main.security.audit.ChainReport;
import main.service.IntegrityService;

public class Launcher {

    public static void main(String[] args) {
        if (args.length > 0 && "verify".equalsIgnoreCase(args[0])) {
            AuditVerifyCli.main(new String[0]);
            return;
        }

        DatabaseManager.initialize();
        DemoSeeder.seedIfEmpty();

        ChainReport report = new IntegrityService().verifyQuiet();
        DatabaseManager.tx(() -> new AuditLog().append(AuditEventType.VERIFICATION_RUN, null,
            "startup;" + (report.ok ? "ok" : "bad seq=" + report.firstBadSeq)));
        if (!report.ok) {
            System.err.println("[AUDIT] " + report);
        }
        Honeypot.check(null);

        Runtime.getRuntime().addShutdownHook(new Thread(DatabaseManager::close));
        UITheme.apply();
        SwingUtilities.invokeLater(() -> {
            if (AppKeyStore.needsAnnouncement()) {
                JOptionPane.showMessageDialog(null,
                    "Teacher invite code for this computer:\n\n"
                        + AppKeyStore.currentInvite()
                        + "\n\nWrite it down. It is stored only in your QuizSecureX data folder, "
                        + "not in the program. A signed-in teacher can show it again or replace it. "
                        + "This message is shown once.\n\n"
                        + "A demo teacher account is already created.",
                    "Teacher invite",
                    JOptionPane.INFORMATION_MESSAGE);
                AppKeyStore.markAnnounced();
            }
            new LoginFrame();
        });
    }
}
