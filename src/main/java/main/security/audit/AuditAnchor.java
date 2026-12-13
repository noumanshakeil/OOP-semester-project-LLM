package main.security.audit;

import java.io.IOException;
import java.nio.file.Files;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Base64;
import main.db.DatabaseManager;
import main.security.AppHome;
import main.security.Canonical;
import main.security.crypto.AppKeyStore;
import main.utils.SecurityUtil;

/**
 * Head HMAC and entry count stored outside the database, themselves
 * MAC'd with the audit key. Deleting the tail of the log leaves the
 * database count behind this file.
 */
public final class AuditAnchor {

    private AuditAnchor() {}

    public static final class Snapshot {
        public final long count;
        public final byte[] head;
        public final boolean macOk;

        Snapshot(long count, byte[] head, boolean macOk) {
            this.count = count;
            this.head = head;
            this.macOk = macOk;
        }
    }

    public static void ensureGenesis() {
        if (Files.exists(AppHome.anchor())) return;
        try {
            if (dbCount() == 0) write(0, new byte[32]);
        } catch (SQLException | IOException e) {
            throw new IllegalStateException("Could not initialise the audit anchor.", e);
        }
    }

    public static void syncFromDatabase() {
        try {
            String sql = "SELECT COUNT(*), hmac FROM audit_log ORDER BY seq DESC LIMIT 1";
            // COUNT(*) with ORDER BY is not what we want. Two queries.
            long count = dbCount();
            byte[] head = new byte[32];
            if (count > 0) {
                try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                        "SELECT hmac FROM audit_log ORDER BY seq DESC LIMIT 1");
                     ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) head = rs.getBytes(1);
                }
            }
            write(count, head);
        } catch (SQLException | IOException e) {
            System.err.println("[AUDIT] Could not update the anchor: " + e.getMessage());
        }
    }

    public static Snapshot read() {
        try {
            if (!Files.exists(AppHome.anchor())) {
                return new Snapshot(0, new byte[32], false);
            }
            long count = 0;
            byte[] head = new byte[32];
            byte[] mac = new byte[0];
            for (String line : Files.readAllLines(AppHome.anchor())) {
                int eq = line.indexOf('=');
                if (eq < 0) continue;
                String k = line.substring(0, eq).trim();
                String v = line.substring(eq + 1).trim();
                switch (k) {
                    case "count" -> count = Long.parseLong(v);
                    case "head" -> head = Base64.getDecoder().decode(v);
                    case "mac" -> mac = Base64.getDecoder().decode(v);
                    default -> { }
                }
            }
            byte[] expect = macOver(count, head);
            return new Snapshot(count, head, SecurityUtil.equal(expect, mac));
        } catch (Exception e) {
            return new Snapshot(0, new byte[32], false);
        }
    }

    private static void write(long count, byte[] head) throws IOException {
        byte[] mac = macOver(count, head);
        String body = "count=" + count + "\n"
            + "head=" + Base64.getEncoder().encodeToString(head) + "\n"
            + "mac=" + Base64.getEncoder().encodeToString(mac) + "\n";
        Files.writeString(AppHome.anchor(), body);
        AppHome.restrict(AppHome.anchor());
    }

    private static byte[] macOver(long count, byte[] head) {
        byte[] body = new Canonical().putLong(count).putBytes(head).toByteArray();
        // Use the key directly so this can run while AppKeyStore is already loaded.
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(AppKeyStore.get().auditMac);
            return mac.doFinal(body);
        } catch (Exception e) {
            throw new IllegalStateException("Anchor MAC failed.", e);
        }
    }

    private static long dbCount() throws SQLException {
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                "SELECT COUNT(*) FROM audit_log");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0;
        }
    }
}
