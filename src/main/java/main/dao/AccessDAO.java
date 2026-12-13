package main.dao;

import main.db.DatabaseManager;
import main.exceptions.DatabaseException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * A student may attempt a quiz only when it is assigned to a class
 * ({@code class_id != 0}) and the student is enrolled in that class.
 * An unassigned quiz is not public.
 */
public class AccessDAO {

    public boolean hasAccess(int quizId, int studentId) {
        String quizSql = "SELECT class_id FROM quizzes WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(quizSql)) {
            ps.setInt(1, quizId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return false;
                int classId = rs.getInt("class_id");
                if (classId == 0) return false;
                return isEnrolled(studentId, classId);
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("check access", e);
        }
    }

    private boolean isEnrolled(int studentId, int classId) throws SQLException {
        String sql = "SELECT 1 FROM class_students WHERE class_id = ? AND student_id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, classId);
            ps.setInt(2, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }
}
