package main.dao;

import main.db.DatabaseManager;
import main.exceptions.DatabaseException;
import main.exceptions.InvalidInputException;
import main.model.AttemptRecord;
import main.model.Result;
import main.utils.SecurityUtil;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class AttemptDAO {

    public static final class GradedAnswer {
        public final int questionId;
        public final String text;
        public final int manualScore;

        public GradedAnswer(int questionId, String text, int manualScore) {
            this.questionId = questionId;
            this.text = text == null ? "" : text;
            this.manualScore = manualScore;
        }
    }

    public static final class Header {
        public final int id;
        public final int studentId;
        public final int quizId;
        public final int score;
        public final int total;
        public final int pending;
        public final int violations;
        public final long attemptedAt;
        public final byte[] signature;
        public final String signerType;
        public final int signerId;
        public final long auditSeq;
        public final byte[] chainHmac;

        Header(int id, int studentId, int quizId, int score, int total, int pending, int violations,
               long attemptedAt, byte[] signature, String signerType, int signerId, long auditSeq, byte[] chainHmac) {
            this.id = id;
            this.studentId = studentId;
            this.quizId = quizId;
            this.score = score;
            this.total = total;
            this.pending = pending;
            this.violations = violations;
            this.attemptedAt = attemptedAt;
            this.signature = signature;
            this.signerType = signerType == null ? "" : signerType;
            this.signerId = signerId;
            this.auditSeq = auditSeq;
            this.chainHmac = chainHmac;
        }
    }

    public int insert(int studentId, int quizId, int score, int total, int pending, int violations, long when) {
        String sql = "INSERT INTO attempts "
            + "(student_id, quiz_id, score, total_marks, pending_marks, violations, attempted_at) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, studentId);
            ps.setInt(2, quizId);
            ps.setInt(3, score);
            ps.setInt(4, total);
            ps.setInt(5, pending);
            ps.setInt(6, violations);
            ps.setLong(7, when);
            ps.executeUpdate();
            return DatabaseManager.lastInsertId();
        } catch (SQLException e) {
            throw DatabaseException.safe("save attempt", e);
        }
    }

    public void insertAnswers(int attemptId, List<GradedAnswer> answers) {
        String sql = "INSERT INTO attempt_answers (attempt_id, question_id, answer_text, manual_score) VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            for (GradedAnswer a : answers) {
                ps.setInt(1, attemptId);
                ps.setInt(2, a.questionId);
                ps.setString(3, a.text);
                ps.setInt(4, a.manualScore);
                ps.addBatch();
            }
            ps.executeBatch();
        } catch (SQLException e) {
            throw DatabaseException.safe("save answers", e);
        }
    }

    public void setAnomaly(int attemptId, String notes) {
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                "UPDATE attempts SET anomaly_notes = ? WHERE id = ?")) {
            ps.setString(1, notes == null ? "" : notes);
            ps.setInt(2, attemptId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("save anomaly note", e);
        }
    }

    public boolean sameAnswersExist(int quizId, int studentId, List<GradedAnswer> mine) {
        String mineKey = answerKey(mine);
        String sql = "SELECT a.id FROM attempts a WHERE a.quiz_id = ? AND a.student_id <> ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, quizId);
            ps.setInt(2, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (mineKey.equals(answerKey(answers(rs.getInt(1))))) return true;
                }
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("compare answers", e);
        }
        return false;
    }

    private static String answerKey(List<GradedAnswer> answers) {
        List<GradedAnswer> copy = new ArrayList<>(answers);
        copy.sort(java.util.Comparator.comparingInt(a -> a.questionId));
        StringBuilder sb = new StringBuilder();
        for (GradedAnswer a : copy) {
            sb.append(a.questionId).append('=').append(a.text).append('\n');
        }
        return sb.toString();
    }

    public void saveSignature(int attemptId, byte[] signature, String signerType, int signerId,
                              long auditSeq, byte[] chainHmac) {
        String sql = "UPDATE attempts SET signature = ?, signer_type = ?, signer_id = ?, audit_seq = ?, chain_hmac = ? "
            + "WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setBytes(1, signature);
            ps.setString(2, signerType);
            ps.setInt(3, signerId);
            ps.setLong(4, auditSeq);
            ps.setBytes(5, chainHmac);
            ps.setInt(6, attemptId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("save signature", e);
        }
    }

    /**
     * Sets the mark for a still-pending subjective answer, then recomputes
     * the attempt score from the answer rows. Calling it twice does not add.
     */
    public void awardPending(int attemptId, int questionId, int marks) {
        int max = questionMax(questionId);
        if (marks < 0 || marks > max) {
            throw new InvalidInputException("Marks must be between 0 and " + max + ".");
        }
        String upd = "UPDATE attempt_answers SET manual_score = ? "
            + "WHERE attempt_id = ? AND question_id = ? AND manual_score = -1";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(upd)) {
            ps.setInt(1, marks);
            ps.setInt(2, attemptId);
            ps.setInt(3, questionId);
            int n = ps.executeUpdate();
            if (n != 1) {
                throw new InvalidInputException("That answer is not waiting for a mark.");
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("save marks", e);
        }
        recompute(attemptId);
    }

    public void recompute(int attemptId) {
        String sql = "SELECT "
            + "COALESCE(SUM(CASE WHEN aa.manual_score >= 0 THEN aa.manual_score ELSE 0 END), 0), "
            + "COALESCE(SUM(CASE WHEN aa.manual_score < 0 THEN q.marks ELSE 0 END), 0) "
            + "FROM attempt_answers aa JOIN questions q ON q.id = aa.question_id "
            + "WHERE aa.attempt_id = ?";
        int score;
        int pending;
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, attemptId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                score = rs.getInt(1);
                pending = rs.getInt(2);
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("recompute score", e);
        }
        String upd = "UPDATE attempts SET score = ?, pending_marks = ? WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(upd)) {
            ps.setInt(1, score);
            ps.setInt(2, pending);
            ps.setInt(3, attemptId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("recompute score", e);
        }
    }

    private int questionMax(int questionId) {
        String sql = "SELECT marks FROM questions WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, questionId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new InvalidInputException("That question does not exist.");
                return rs.getInt(1);
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("read question marks", e);
        }
    }

    public Header header(int attemptId) {
        String sql = "SELECT * FROM attempts WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, attemptId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return mapHeader(rs);
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("read attempt", e);
        }
    }

    public List<GradedAnswer> answers(int attemptId) {
        List<GradedAnswer> list = new ArrayList<>();
        String sql = "SELECT question_id, answer_text, manual_score FROM attempt_answers "
            + "WHERE attempt_id = ? ORDER BY question_id";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, attemptId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new GradedAnswer(rs.getInt(1), rs.getString(2), rs.getInt(3)));
                }
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("read answers", e);
        }
        return list;
    }

    public List<Integer> systemSignedFinal(int teacherId) {
        String sql = "SELECT a.id FROM attempts a "
            + "JOIN quizzes q ON q.id = a.quiz_id "
            + "LEFT JOIN classes c ON c.id = q.class_id "
            + "WHERE a.signer_type = 'SYSTEM' AND a.pending_marks = 0 "
            + "AND (q.owner_id = ? OR c.teacher_id = ?)";
        List<Integer> ids = new ArrayList<>();
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, teacherId);
            ps.setInt(2, teacherId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) ids.add(rs.getInt(1));
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("list countersign candidates", e);
        }
        return ids;
    }

    public boolean hasAttempted(int studentId, int quizId) {
        String sql = "SELECT 1 FROM attempts WHERE student_id = ? AND quiz_id = ? LIMIT 1";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, studentId);
            ps.setInt(2, quizId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("check attempt", e);
        }
    }

    public Set<Integer> attemptedQuizIds(int studentId) {
        Set<Integer> ids = new java.util.HashSet<>();
        String sql = "SELECT DISTINCT quiz_id FROM attempts WHERE student_id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) ids.add(rs.getInt("quiz_id"));
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("list attempts", e);
        }
        return ids;
    }

    public List<AttemptRecord> findByStudentId(int studentId) {
        return queryAttempts("SELECT * FROM attempts WHERE student_id = ? ORDER BY attempted_at DESC", studentId);
    }

    public List<AttemptRecord> findByStudentIds(List<Integer> studentIds) {
        if (studentIds == null || studentIds.isEmpty()) return Collections.emptyList();
        StringBuilder ph = new StringBuilder();
        for (int i = 0; i < studentIds.size(); i++) {
            if (i > 0) ph.append(',');
            ph.append('?');
        }
        String sql = "SELECT * FROM attempts WHERE student_id IN (" + ph + ") ORDER BY attempted_at DESC";
        return queryAttempts(sql, studentIds.toArray());
    }

    public List<AttemptRecord> findPendingSubjective(List<Integer> studentIds) {
        if (studentIds == null || studentIds.isEmpty()) return Collections.emptyList();
        StringBuilder ph = new StringBuilder();
        for (int i = 0; i < studentIds.size(); i++) {
            if (i > 0) ph.append(',');
            ph.append('?');
        }
        String sql = "SELECT DISTINCT a.* FROM attempts a "
            + "JOIN attempt_answers aa ON aa.attempt_id = a.id "
            + "JOIN questions q ON q.id = aa.question_id "
            + "WHERE a.student_id IN (" + ph + ") AND aa.manual_score = -1 AND q.type = 'SUBJECTIVE' "
            + "ORDER BY a.attempted_at DESC";
        return queryAttempts(sql, studentIds.toArray());
    }

    public Map<Integer, Integer> loadAwardedMarks(int attemptId) {
        Map<Integer, Integer> map = new LinkedHashMap<>();
        for (GradedAnswer a : answers(attemptId)) map.put(a.questionId, a.manualScore);
        return map;
    }

    public int countPending(int attemptId) {
        String sql = "SELECT COUNT(*) FROM attempt_answers aa "
            + "JOIN questions q ON q.id = aa.question_id "
            + "WHERE aa.attempt_id = ? AND aa.manual_score = -1 AND q.type = 'SUBJECTIVE'";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, attemptId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("count pending", e);
        }
    }

    private List<AttemptRecord> queryAttempts(String sql, Object... args) {
        List<AttemptRecord> list = new ArrayList<>();
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) {
                if (args[i] instanceof Integer n) ps.setInt(i + 1, n);
                else ps.setObject(i + 1, args[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapAttempt(rs));
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("list attempts", e);
        }
        return list;
    }

    private Header mapHeader(ResultSet rs) throws SQLException {
        return new Header(
            rs.getInt("id"),
            rs.getInt("student_id"),
            rs.getInt("quiz_id"),
            rs.getInt("score"),
            rs.getInt("total_marks"),
            rs.getInt("pending_marks"),
            rs.getInt("violations"),
            rs.getLong("attempted_at"),
            rs.getBytes("signature"),
            rs.getString("signer_type"),
            rs.getInt("signer_id"),
            rs.getLong("audit_seq"),
            rs.getBytes("chain_hmac"));
    }

    private AttemptRecord mapAttempt(ResultSet rs) throws SQLException {
        Header h = mapHeader(rs);
        String studentName = lookupName(h.studentId);
        String quizTitle = lookupTitle(h.quizId);
        Map<Integer, String> answers = new LinkedHashMap<>();
        for (GradedAnswer a : answers(h.id)) answers.put(a.questionId, a.text);
        AttemptRecord record = new AttemptRecord(
            h.id, h.studentId, studentName, h.quizId, quizTitle, answers,
            new Result(h.score, h.total, h.pending), h.violations, h.attemptedAt);
        String notes = rs.getString("anomaly_notes");
        record.setAnomaly(notes == null ? "" : notes);
        record.setIntegrity(
            h.signature == null ? "UNSIGNED" : "UNCHECKED",
            h.signerType,
            SecurityUtil.fingerprint(h.signature));
        return record;
    }

    private String lookupName(int userId) throws SQLException {
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                "SELECT username FROM users WHERE id = ?")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : "Student #" + userId;
            }
        }
    }

    private String lookupTitle(int quizId) throws SQLException {
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                "SELECT title FROM quizzes WHERE id = ?")) {
            ps.setInt(1, quizId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : "Quiz #" + quizId;
            }
        }
    }
}
