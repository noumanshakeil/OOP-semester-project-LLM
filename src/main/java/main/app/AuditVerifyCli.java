package main.app;

import main.db.DatabaseManager;
import main.security.audit.ChainReport;
import main.security.crypto.ResultSigner;
import main.security.exam.AttemptCheck;
import main.service.IntegrityService;

/**
 * Offline check of the audit chain and signed results.
 * Uses the keystore in the app-data directory; it does not trust the database alone.
 *
 * <pre>java -cp target/quizsecurex.jar main.app.AuditVerifyCli</pre>
 */
public class AuditVerifyCli {

    public static void main(String[] args) {
        DatabaseManager.initialize();
        ChainReport report = new IntegrityService().verifyQuiet();
        System.out.println("Audit chain: " + report);
        if (!report.ok) {
            System.out.println("First bad row: " + report.firstBadSeq);
            System.out.println(report.reason);
        }

        ResultSigner signer = new ResultSigner();
        int bad = 0;
        int seen = 0;
        try (var ps = DatabaseManager.get().prepareStatement("SELECT id FROM attempts ORDER BY id");
             var rs = ps.executeQuery()) {
            while (rs.next()) {
                seen++;
                AttemptCheck check = signer.verify(rs.getInt(1));
                if (!check.valid) {
                    bad++;
                    System.out.println("INVALID attempt " + check.attemptId + " — " + check.detail);
                }
            }
        } catch (Exception e) {
            System.err.println("Could not read attempts.");
            e.printStackTrace(System.err);
            System.exit(2);
        }
        System.out.println("Signed results checked: " + seen + ", invalid: " + bad);
        System.exit(report.ok && bad == 0 ? 0 : 1);
    }
}
