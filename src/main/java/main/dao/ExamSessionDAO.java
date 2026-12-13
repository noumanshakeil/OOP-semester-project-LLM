package main.dao;

import main.db.DatabaseManager;
import main.exceptions.DatabaseException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public class ExamSessionDAO {

    public static final class Row {
        public final byte[] token;
        public final int studentId;
        public final int quizId;
        public final long issuedAt;
        public final long expiresAt;
        public final int used;
        public final int violations;

        Row(byte[] token, int studentId, int quizId, long issuedAt, long expiresAt, int used, int violations) {
            this.token = token;
            this.studentId = studentId;
            this.quizId = quizId;
            this.issuedAt = issuedAt;
            this.expiresAt = expiresAt;
            this.used = used;
            this.violations = violations;
        }
    }

    public void revokeOpen(int studentId, int quizId) {
        String sql = "UPDATE exam_sessions SET used = 1 WHERE student_id = ? AND quiz_id = ? AND used = 0";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, studentId);
            ps.setInt(2, quizId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("revoke exam session", e);
        }
    }

    public void insert(byte[] token, int studentId, int quizId, long issuedAt, long expiresAt,
                       byte[] seed, String questionOrder, String optionOrder) {
        String sql = "INSERT INTO exam_sessions "
            + "(token, student_id, quiz_id, issued_at, expires_at, used, violations, seed, question_order, option_order) "
            + "VALUES (?, ?, ?, ?, ?, 0, 0, ?, ?, ?)";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setBytes(1, token);
            ps.setInt(2, studentId);
            ps.setInt(3, quizId);
            ps.setLong(4, issuedAt);
            ps.setLong(5, expiresAt);
            ps.setBytes(6, seed);
            ps.setString(7, questionOrder);
            ps.setString(8, optionOrder);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("create exam session", e);
        }
    }

    public Row find(byte[] token) {
        String sql = "SELECT token, student_id, quiz_id, issued_at, expires_at, used, violations "
            + "FROM exam_sessions WHERE token = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setBytes(1, token);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new Row(rs.getBytes(1), rs.getInt(2), rs.getInt(3),
                    rs.getLong(4), rs.getLong(5), rs.getInt(6), rs.getInt(7));
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("read exam session", e);
        }
    }

    /** Atomic consume. Returns the number of rows updated (1 or 0). */
    public int consume(byte[] token, int studentId, long now) {
        String sql = "UPDATE exam_sessions SET used = 1 "
            + "WHERE token = ? AND student_id = ? AND used = 0 AND expires_at > ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setBytes(1, token);
            ps.setInt(2, studentId);
            ps.setLong(3, now);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("consume exam session", e);
        }
    }

    /** Increments up to 3. Returns the current count, or -1 if the token is not live. */
    public int bumpViolation(byte[] token, int studentId, long now) {
        String upd = "UPDATE exam_sessions SET violations = violations + 1 "
            + "WHERE token = ? AND student_id = ? AND used = 0 AND expires_at > ? AND violations < 3";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(upd)) {
            ps.setBytes(1, token);
            ps.setInt(2, studentId);
            ps.setLong(3, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("record violation", e);
        }
        Row row = find(token);
        if (row == null || row.studentId != studentId || row.used != 0 || row.expiresAt <= now) return -1;
        return row.violations;
    }
}
