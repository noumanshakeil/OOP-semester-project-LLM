package main.security.audit;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import main.db.DatabaseManager;
import main.exceptions.DatabaseException;
import main.security.Canonical;
import main.security.authz.Session;
import main.security.crypto.AppKeyStore;
import main.utils.SecurityUtil;

/**
 * Append-only HMAC-SHA256 hash chain. Each row's MAC covers the previous
 * MAC, so editing or deleting a row breaks the chain at a definite sequence
 * number. A plain SHA-256 of the same bytes will not verify: the key never
 * leaves the keystore.
 */
public final class AuditLog {

    public static final class Entry {
        public final long seq;
        public final byte[] hmac;
        public Entry(long seq, byte[] hmac) {
            this.seq = seq;
            this.hmac = hmac;
        }
    }

    /** Display row for the Integrity Center. The MAC key is not included. */
    public static final class Preview {
        public final long seq;
        public final String event;
        public final String fingerprint;

        public Preview(long seq, String event, String fingerprint) {
            this.seq = seq;
            this.event = event;
            this.fingerprint = fingerprint;
        }
    }

    public List<Preview> preview() {
        List<Preview> out = new ArrayList<>();
        for (Row row : loadAll()) {
            out.add(new Preview(row.seq, row.eventType, SecurityUtil.fingerprint(row.hmac)));
        }
        return out;
    }

    private static final class Row {
        long seq;
        long ts;
        int actorId;
        String actorRole;
        String eventType;
        String details;
        byte[] prev;
        byte[] hmac;
    }

    public Entry append(AuditEventType type, Session actor, String details) {
        String safe = details == null ? "" : details;
        if (safe.length() > 500) safe = safe.substring(0, 500);
        try {
            long seq;
            byte[] prev;
            try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                    "SELECT seq, hmac FROM audit_log ORDER BY seq DESC LIMIT 1");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    seq = rs.getLong(1) + 1;
                    prev = rs.getBytes(2);
                } else {
                    seq = 1;
                    prev = new byte[32];
                }
            }
            long ts = System.currentTimeMillis();
            int actorId = actor == null ? 0 : actor.userId();
            String role = actor == null ? "" : actor.role();
            byte[] body = body(seq, ts, actorId, role, type.name(), safe, prev);
            byte[] hmac = AppKeyStore.hmac(body);
            String sql = "INSERT INTO audit_log (seq, ts, actor_id, actor_role, event_type, details, prev_hmac, hmac) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
                ps.setLong(1, seq);
                ps.setLong(2, ts);
                ps.setInt(3, actorId);
                ps.setString(4, role);
                ps.setString(5, type.name());
                ps.setString(6, safe);
                ps.setBytes(7, prev);
                ps.setBytes(8, hmac);
                ps.executeUpdate();
            }
            return new Entry(seq, hmac);
        } catch (SQLException e) {
            throw DatabaseException.safe("append audit", e);
        }
    }

    /** Canonical bytes of one stored row, for tests that recompute a hash without the key. */
    public byte[] canonicalBody(long seq) {
        Row row = find(seq);
        if (row == null) return null;
        return body(row.seq, row.ts, row.actorId, row.actorRole, row.eventType, row.details, row.prev);
    }

    public ChainReport verify() {
        List<Row> rows = loadAll();
        byte[] prev = new byte[32];
        long expected = 1;
        String headFp = SecurityUtil.fingerprint(prev);
        for (Row row : rows) {
            if (row.seq != expected) {
                return ChainReport.bad(rows.size(), (int) AuditAnchor.read().count,
                    (int) expected, "Missing audit row " + expected + ".", headFp);
            }
            if (!SecurityUtil.equal(row.prev, prev)) {
                return ChainReport.bad(rows.size(), (int) AuditAnchor.read().count,
                    (int) row.seq, "Previous-link mismatch at row " + row.seq + ".", headFp);
            }
            byte[] expect = AppKeyStore.hmac(body(row.seq, row.ts, row.actorId, row.actorRole,
                row.eventType, row.details, row.prev));
            if (!SecurityUtil.equal(expect, row.hmac)) {
                return ChainReport.bad(rows.size(), (int) AuditAnchor.read().count,
                    (int) row.seq, "HMAC mismatch at row " + row.seq + ".", headFp);
            }
            prev = row.hmac;
            headFp = SecurityUtil.fingerprint(prev);
            expected++;
        }
        AuditAnchor.Snapshot anchor = AuditAnchor.read();
        if (!anchor.macOk) {
            return ChainReport.bad(rows.size(), (int) anchor.count,
                rows.isEmpty() ? 1 : (int) rows.get(rows.size() - 1).seq,
                "Audit anchor file failed its MAC.", headFp);
        }
        if (anchor.count > rows.size()) {
            int missing = rows.size() + 1;
            return ChainReport.bad(rows.size(), (int) anchor.count, missing,
                "Log truncated: anchor expects " + anchor.count
                    + " entries, database has " + rows.size() + ". First missing row is " + missing + ".",
                headFp);
        }
        if (anchor.count < rows.size() || !SecurityUtil.equal(anchor.head, prev)) {
            // The chain itself is valid and longer than the anchor: a crash
            // between commit and the anchor write. Repair, do not call it tampering.
            if (anchor.count < rows.size() && SecurityUtil.equal(anchor.head, headBefore(rows, anchor.count))) {
                AuditAnchor.syncFromDatabase();
                return ChainReport.good(rows.size(), headFp);
            }
            return ChainReport.bad(rows.size(), (int) anchor.count,
                (int) Math.max(1, anchor.count),
                "Anchor head does not match the log.", headFp);
        }
        return ChainReport.good(rows.size(), headFp);
    }

    private byte[] headBefore(List<Row> rows, long count) {
        if (count <= 0) return new byte[32];
        if (count > rows.size()) return new byte[32];
        return rows.get((int) count - 1).hmac;
    }

    private Row find(long seq) {
        for (Row row : loadAll()) if (row.seq == seq) return row;
        return null;
    }

    private List<Row> loadAll() {
        List<Row> rows = new ArrayList<>();
        String sql = "SELECT seq, ts, actor_id, actor_role, event_type, details, prev_hmac, hmac "
            + "FROM audit_log ORDER BY seq";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Row row = new Row();
                row.seq = rs.getLong(1);
                row.ts = rs.getLong(2);
                row.actorId = rs.getInt(3);
                row.actorRole = rs.getString(4);
                row.eventType = rs.getString(5);
                row.details = rs.getString(6);
                row.prev = rs.getBytes(7);
                row.hmac = rs.getBytes(8);
                rows.add(row);
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("read audit", e);
        }
        return rows;
    }

    static byte[] body(long seq, long ts, int actorId, String role, String type, String details, byte[] prev) {
        return new Canonical()
            .putLong(seq)
            .putLong(ts)
            .putInt(actorId)
            .putString(role)
            .putString(type)
            .putString(details)
            .putBytes(prev)
            .toByteArray();
    }
}
