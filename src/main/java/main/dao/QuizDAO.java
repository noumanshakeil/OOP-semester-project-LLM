package main.dao;

import main.db.DatabaseManager;
import main.exceptions.DatabaseException;
import main.model.MCQQuestion;
import main.model.Question;
import main.model.Quiz;
import main.model.SubjectiveQuestion;
import main.security.crypto.AesGcm;
import main.security.crypto.FieldCipher;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.SecretKey;

public class QuizDAO {

    public void save(Quiz quiz) {
        String quizSql = "INSERT INTO quizzes (title, class_id, owner_id, time_limit_seconds, opens_at, closes_at) "
            + "VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(quizSql)) {
            ps.setString(1, quiz.getTitle());
            ps.setInt(2, quiz.getClassId());
            ps.setInt(3, quiz.getOwnerId());
            ps.setInt(4, quiz.getTimeLimitSeconds());
            ps.setLong(5, quiz.getOpensAt());
            ps.setLong(6, quiz.getClosesAt());
            ps.executeUpdate();
            quiz.setId(DatabaseManager.lastInsertId());
        } catch (SQLException e) {
            throw DatabaseException.safe("save quiz", e);
        }

        SecretKey dek = AesGcm.randomKey();
        String keySql = "INSERT INTO quiz_keys (quiz_id, wrapped_dek) VALUES (?, ?)";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(keySql)) {
            ps.setInt(1, quiz.getId());
            ps.setBytes(2, FieldCipher.wrapDek(quiz.getId(), dek));
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("save quiz key", e);
        }

        int pos = 0;
        for (Question q : quiz.getQuestions()) {
            saveQuestion(dek, q, quiz.getId(), pos++);
        }
    }

    public void updateClassId(int quizId, int classId) {
        String sql = "UPDATE quizzes SET class_id = ? WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, classId);
            ps.setInt(2, quizId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("update quiz class", e);
        }
    }

    public void setWindow(int quizId, long opensAt, long closesAt) {
        String sql = "UPDATE quizzes SET opens_at = ?, closes_at = ? WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setLong(1, opensAt);
            ps.setLong(2, closesAt);
            ps.setInt(3, quizId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("update quiz window", e);
        }
    }

    public Quiz findHeader(int id) {
        String sql = "SELECT * FROM quizzes WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return mapHeader(rs);
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("read quiz", e);
        }
    }

    /** Titles, marks, and counts only. Ciphertext is not decrypted. */
    public Quiz loadMeta(int id) {
        Quiz quiz = findHeader(id);
        if (quiz == null) return null;
        attachMeta(quiz);
        return quiz;
    }

    public Quiz loadForTeacher(int id) {
        return loadDecrypted(id, true);
    }

    /** Question text and options only. The correct answer is not decrypted. */
    public Quiz loadForStudent(int id) {
        return loadDecrypted(id, false);
    }

    public List<Quiz> listOwned(int teacherId) {
        String sql = "SELECT DISTINCT q.* FROM quizzes q "
            + "LEFT JOIN classes c ON c.id = q.class_id "
            + "WHERE (q.owner_id = ? OR c.teacher_id = ?) AND COALESCE(q.is_decoy,0)=0 ORDER BY q.id";
        return queryList(sql, teacherId, teacherId, true);
    }

    public List<Quiz> listForClass(int classId) {
        String sql = "SELECT * FROM quizzes WHERE class_id = ? AND COALESCE(is_decoy,0)=0 ORDER BY id";
        return queryList(sql, classId, true);
    }

    public List<Quiz> listForStudent(int studentId) {
        String sql = "SELECT q.* FROM quizzes q "
            + "JOIN class_students cs ON cs.class_id = q.class_id "
            + "WHERE cs.student_id = ? AND q.class_id != 0 AND COALESCE(q.is_decoy,0)=0 ORDER BY q.id";
        return queryList(sql, studentId, true);
    }

    private List<Quiz> queryList(String sql, int a, boolean meta) {
        return queryList(sql, a, null, meta);
    }

    private List<Quiz> queryList(String sql, int a, Integer b, boolean meta) {
        List<Quiz> list = new ArrayList<>();
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, a);
            if (b != null) ps.setInt(2, b);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Quiz quiz = mapHeader(rs);
                    if (meta) attachMeta(quiz);
                    list.add(quiz);
                }
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("list quizzes", e);
        }
        return list;
    }

    private Quiz loadDecrypted(int id, boolean withCorrect) {
        Quiz quiz = findHeader(id);
        if (quiz == null) return null;
        SecretKey dek = loadDek(id);
        String sql = "SELECT * FROM questions WHERE quiz_id = ? ORDER BY position";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) quiz.addQuestion(mapQuestion(rs, dek, withCorrect));
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("read questions", e);
        }
        return quiz;
    }

    private void attachMeta(Quiz quiz) {
        String sql = "SELECT id, type, marks FROM questions WHERE quiz_id = ? ORDER BY position";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, quiz.getId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int qid = rs.getInt("id");
                    int marks = rs.getInt("marks");
                    if ("MCQ".equals(rs.getString("type"))) {
                        quiz.addQuestion(new MCQQuestion(qid, "", marks, List.of(), null));
                    } else {
                        quiz.addQuestion(new SubjectiveQuestion(qid, "", marks));
                    }
                }
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("read question metadata", e);
        }
    }

    private Question mapQuestion(ResultSet rs, SecretKey dek, boolean withCorrect) throws SQLException {
        int id = rs.getInt("id");
        int quizId = rs.getInt("quiz_id");
        String type = rs.getString("type");
        int marks = rs.getInt("marks");
        String text = openField(dek, quizId, id, "question_text", rs.getString("question_text"));
        if ("MCQ".equals(type)) {
            String correct = null;
            if (withCorrect) {
                correct = openField(dek, quizId, id, "correct_answer", rs.getString("correct_answer"));
            }
            return new MCQQuestion(id, text, marks, loadOptions(dek, quizId, id), correct);
        }
        return new SubjectiveQuestion(id, text, marks);
    }

    private List<String> loadOptions(SecretKey dek, int quizId, int questionId) throws SQLException {
        List<String> opts = new ArrayList<>();
        String sql = "SELECT position, option_text FROM question_options WHERE question_id = ? ORDER BY position";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, questionId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int pos = rs.getInt("position");
                    opts.add(openField(dek, quizId, questionId, "option:" + pos, rs.getString("option_text")));
                }
            }
        }
        return opts;
    }

    private String openField(SecretKey dek, int quizId, int questionId, String field, String stored) {
        if (stored == null) return null;
        if (!stored.startsWith("QSX1:")) return stored;
        if (dek == null) {
            throw new main.exceptions.IntegrityException("Stored data failed an integrity check.");
        }
        return FieldCipher.open(dek, quizId, questionId, field, stored);
    }

    private SecretKey loadDek(int quizId) {
        String sql = "SELECT wrapped_dek FROM quiz_keys WHERE quiz_id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, quizId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return FieldCipher.unwrapDek(quizId, rs.getBytes(1));
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("read quiz key", e);
        }
    }

    private Quiz mapHeader(ResultSet rs) throws SQLException {
        Quiz quiz = new Quiz(rs.getInt("id"), rs.getString("title"), rs.getInt("class_id"));
        quiz.setOwnerId(rs.getInt("owner_id"));
        quiz.setTimeLimitSeconds(rs.getInt("time_limit_seconds"));
        quiz.setWindow(rs.getLong("opens_at"), rs.getLong("closes_at"));
        return quiz;
    }

    private void saveQuestion(SecretKey dek, Question q, int quizId, int position) {
        String sql = "INSERT INTO questions (quiz_id, position, type, question_text, marks, correct_answer) "
            + "VALUES (?, ?, ?, '.', ?, '.')";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, quizId);
            ps.setInt(2, position);
            ps.setString(3, q instanceof MCQQuestion ? "MCQ" : "SUBJECTIVE");
            ps.setInt(4, q.getMarks());
            ps.executeUpdate();
            int qid = DatabaseManager.lastInsertId();
            q.setId(qid);
            String text = FieldCipher.seal(dek, quizId, qid, "question_text", q.getQuestionText());
            String correct = ".";
            if (q instanceof MCQQuestion mcq) {
                correct = FieldCipher.seal(dek, quizId, qid, "correct_answer", mcq.getCorrectAnswer());
            }
            try (PreparedStatement up = DatabaseManager.get().prepareStatement(
                    "UPDATE questions SET question_text = ?, correct_answer = ? WHERE id = ?")) {
                up.setString(1, text);
                up.setString(2, correct);
                up.setInt(3, qid);
                up.executeUpdate();
            }
            if (q instanceof MCQQuestion mcq) {
                saveOptions(dek, quizId, qid, mcq.getOptions());
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("save question", e);
        }
    }

    private void saveOptions(SecretKey dek, int quizId, int questionId, List<String> options) throws SQLException {
        String sql = "INSERT INTO question_options (question_id, position, option_text) VALUES (?, ?, ?)";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            for (int i = 0; i < options.size(); i++) {
                ps.setInt(1, questionId);
                ps.setInt(2, i);
                ps.setString(3, FieldCipher.seal(dek, quizId, questionId, "option:" + i, options.get(i)));
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }
}
