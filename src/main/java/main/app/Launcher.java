package main.app;

import javax.swing.SwingUtilities;
import main.db.DatabaseManager;
import main.gui.LoginFrame;
import main.gui.UITheme;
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

        Runtime.getRuntime().addShutdownHook(new Thread(DatabaseManager::close));
        UITheme.apply();
        SwingUtilities.invokeLater(LoginFrame::new);
    }
}
