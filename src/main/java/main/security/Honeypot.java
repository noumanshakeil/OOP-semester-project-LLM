package main.security;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Base64;
import java.util.List;
import main.dao.QuizDAO;
import main.db.DatabaseManager;
import main.exceptions.AuthorizationException;
import main.exceptions.DatabaseException;
import main.model.MCQQuestion;
import main.model.Quiz;
import main.security.audit.AuditEventType;
import main.security.audit.AuditLog;
import main.security.auth.PasswordHasher;
import main.security.authz.Session;
import main.security.crypto.AppKeyStore;
import main.utils.SecurityUtil;

/**
 * Decoy administrator and a decoy answer-key row. Login attempts and
 * in-app reads are logged. Edits and deletion are detected because a
 * MAC of the row is kept outside the database. A plain SELECT from
 * another program is not visible until the row changes.
 */
public final class Honeypot {

    public static final String DECOY_USERNAME = "quiz.administrator";

    private Honeypot() {}

    public static void ensure() {
        try {
            int userId = decoyUserId();
            if (userId == 0) userId = insertDecoyUser();
            if (decoyQuizId() == 0) insertDecoyQuiz(userId);
            if (canaryMissing()) insertCanary();
        } catch (SQLException e) {
            throw DatabaseException.safe("prepare honeytoken", e);
        }
    }

    public static void noteLogin() {
        DatabaseManager.tx(() -> new AuditLog().append(AuditEventType.HONEYTOKEN, null,
            "high;login attempt on decoy account"));
    }

    public static void guardQuiz(Session session, int quizId) {
        if (!isDecoyQuiz(quizId)) return;
        DatabaseManager.tx(() -> new AuditLog().append(AuditEventType.HONEYTOKEN, session,
            "high;in-app read of decoy quiz " + quizId));
        throw new AuthorizationException("Access denied.");
    }

    /** Records a high-severity event when the canary row was edited or removed. */
    public static void check(Session session) {
        try {
            String actual = canaryMac();
            String stored = readMacFile();
            if (stored == null) {
                if (actual != null) writeMacFile(actual);
                return;
            }
            if (actual != null && SecurityUtil.equal(
                    stored.getBytes(StandardCharsets.US_ASCII),
                    actual.getBytes(StandardCharsets.US_ASCII))) {
                return;
            }
            String stamp = actual == null ? "removed" : actual;
            if (stamp.equals(readAlertStamp())) return;
            DatabaseManager.tx(() -> new AuditLog().append(AuditEventType.HONEYTOKEN, session,
                "high;decoy answer key " + (actual == null ? "removed" : "modified")));
            writeAlertStamp(stamp);
        } catch (Exception e) {
            System.err.println("[HONEY] check failed: " + e.getMessage());
        }
    }

    public static String alertSummary() {
        check(null);
        int n = DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM audit_log WHERE event_type = 'HONEYTOKEN'");
        if (n == 0) return null;
        return n + " honeytoken alert" + (n == 1 ? "" : "s")
            + ". A decoy account was tried, or the decoy answer key was opened in the app or changed in the database.";
    }

    private static boolean isDecoyQuiz(int quizId) {
        return DatabaseManager.queryInt(
            "SELECT COALESCE(is_decoy,0) FROM quizzes WHERE id = ?", quizId) == 1;
    }

    private static int decoyUserId() throws SQLException {
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                "SELECT id FROM users WHERE is_decoy = 1 LIMIT 1");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private static int insertDecoyUser() throws SQLException {
        char[] junk = new char[24];
        byte[] raw = SecurityUtil.randomBytes(24);
        for (int i = 0; i < junk.length; i++) {
            junk[i] = (char) ('a' + (raw[i] & 15));
        }
        String hash = new PasswordHasher().hash(junk);
        SecurityUtil.wipe(junk);
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                "INSERT INTO users (username, password, role, is_decoy) VALUES (?, ?, 'TEACHER', 1)")) {
            ps.setString(1, DECOY_USERNAME);
            ps.setString(2, hash);
            ps.executeUpdate();
        }
        return DatabaseManager.lastInsertId();
    }

    private static int decoyQuizId() throws SQLException {
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                "SELECT id FROM quizzes WHERE is_decoy = 1 LIMIT 1");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private static void insertDecoyQuiz(int ownerId) {
        Quiz quiz = new Quiz(0, "Staff answer key", 0);
        quiz.setOwnerId(ownerId);
        quiz.setTimeLimitSeconds(60);
        quiz.addQuestion(new MCQQuestion(0, "Reserved", 1,
            List.of("keep", "away", "from", "students"), "away"));
        new QuizDAO().save(quiz);
        DatabaseManager.exec("UPDATE quizzes SET is_decoy = 1 WHERE id = ?", quiz.getId());
    }

    private static boolean canaryMissing() throws SQLException {
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                "SELECT 1 FROM decoy_answer_key WHERE id = 1");
             ResultSet rs = ps.executeQuery()) {
            return !rs.next();
        }
    }

    private static void insertCanary() throws SQLException {
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                "INSERT INTO decoy_answer_key (id, label, answers) VALUES (1, ?, ?)")) {
            ps.setString(1, "Final paper");
            ps.setString(2, "Q1=B; Q2=D; Q3=A; Q4=C");
            ps.executeUpdate();
        }
        writeMacFile(canaryMac());
    }

    private static String canaryMac() {
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                "SELECT label, answers FROM decoy_answer_key WHERE id = 1");
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) return null;
            byte[] body = new Canonical().putString(rs.getString(1)).putString(rs.getString(2)).toByteArray();
            return Base64.getEncoder().encodeToString(AppKeyStore.hmac(body));
        } catch (SQLException e) {
            throw DatabaseException.safe("read decoy", e);
        }
    }

    private static java.nio.file.Path macPath() {
        return AppHome.dir().resolve("decoy.mac");
    }

    private static java.nio.file.Path stampPath() {
        return AppHome.dir().resolve("decoy.alert");
    }

    private static String readMacFile() {
        try {
            if (!Files.exists(macPath())) return null;
            return Files.readString(macPath()).trim();
        } catch (Exception e) {
            return null;
        }
    }

    private static void writeMacFile(String mac) {
        try {
            Files.writeString(macPath(), mac + "\n");
            AppHome.restrict(macPath());
        } catch (Exception e) {
            throw new IllegalStateException("Could not store the decoy MAC.", e);
        }
    }

    private static String readAlertStamp() {
        try {
            if (!Files.exists(stampPath())) return "";
            return Files.readString(stampPath()).trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static void writeAlertStamp(String stamp) {
        try {
            Files.writeString(stampPath(), stamp + "\n");
        } catch (Exception ignored) {}
    }
}
