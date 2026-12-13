package main.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import main.db.DatabaseManager;
import main.security.audit.AuditEventType;
import main.security.audit.AuditLog;
import main.security.audit.ChainReport;
import main.utils.SecurityUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AuditChainTest {

    private SecuritySupport lab;
    private final AuditLog audit = new AuditLog();

    @BeforeEach
    void setUp() throws Exception {
        lab = SecuritySupport.open();
    }

    @AfterEach
    void tearDown() {
        lab.close();
    }

    @Test
    void editingARowBreaksTheChainAtThatRow() {
        appendThree();
        byte[] body = audit.canonicalBody(2);
        byte[] forged = SecurityUtil.sha256(body);
        byte[] real = hmac(2);
        assertFalse(SecurityUtil.equal(forged, real),
            "SHA-256 of the canonical bytes is not the HMAC");

        DatabaseManager.exec("UPDATE audit_log SET hmac = ? WHERE seq = 2", forged);
        ChainReport report = audit.verify();
        assertFalse(report.ok);
        assertEquals(2, report.firstBadSeq);
        assertTrue(report.reason.toLowerCase().contains("hmac"));
    }

    @Test
    void deletingAMiddleRowNamesThatRow() {
        appendThree();
        DatabaseManager.exec("DELETE FROM audit_log WHERE seq = 2");
        ChainReport report = audit.verify();
        assertFalse(report.ok);
        assertEquals(2, report.firstBadSeq);
    }

    @Test
    void truncatingTheTailMismatchesTheAnchor() {
        appendThree();
        DatabaseManager.exec("DELETE FROM audit_log WHERE seq = 3");
        ChainReport report = audit.verify();
        assertFalse(report.ok);
        assertEquals(3, report.firstBadSeq);
        assertTrue(report.reason.toLowerCase().contains("truncat"));
        assertEquals(3, report.anchorCount);
        assertEquals(2, report.entries);
    }

    @Test
    void removingTheAnchorFileIsDetected() throws Exception {
        appendThree();
        Files.delete(main.security.AppHome.anchor());
        ChainReport report = audit.verify();
        assertFalse(report.ok);
        assertNotNull(report.firstBadSeq);
    }

    private void appendThree() {
        for (int i = 0; i < 3; i++) {
            int n = i;
            DatabaseManager.tx(() -> audit.append(AuditEventType.LOGIN_FAILURE, null, "n=" + n));
        }
        assertTrue(audit.verify().ok);
    }

    private static byte[] hmac(int seq) {
        try (var ps = DatabaseManager.get().prepareStatement(
                "SELECT hmac FROM audit_log WHERE seq = ?")) {
            ps.setInt(1, seq);
            try (var rs = ps.executeQuery()) {
                rs.next();
                return rs.getBytes(1);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
