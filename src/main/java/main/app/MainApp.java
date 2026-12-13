package main.app;

/**
 * The old console client duplicated login and could start a quiz without
 * the exam token or the authorizer. It is intentionally disabled.
 * Use {@link Launcher} for the application and {@link AuditVerifyCli} to
 * check the audit chain.
 */
public class MainApp {

    public static void main(String[] args) {
        if (args.length > 0 && "verify".equalsIgnoreCase(args[0])) {
            AuditVerifyCli.main(new String[0]);
            return;
        }
        System.err.println("The legacy console client has been disabled.");
        System.err.println("It duplicated login and bypassed access control.");
        System.err.println("Run main.app.Launcher instead.");
        System.exit(2);
    }
}
