package main.dao;

import main.db.DatabaseManager;
import main.exceptions.DatabaseException;
import main.model.Student;
import main.model.Teacher;
import main.model.User;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class UserDAO {

    public static final class AuthRow {
        public final int id;
        public final String username;
        public final String passwordHash;
        public final String role;
        public final int failures;
        public final long lockedUntil;
        public final boolean decoy;

        AuthRow(int id, String username, String passwordHash, String role, int failures, long lockedUntil, boolean decoy) {
            this.id = id;
            this.username = username;
            this.passwordHash = passwordHash;
            this.role = role;
            this.failures = failures;
            this.lockedUntil = lockedUntil;
            this.decoy = decoy;
        }
    }

    public void save(User user) {
        String sql = "INSERT INTO users (username, password, role) VALUES (?, ?, ?)";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setString(1, user.getUsername());
            ps.setString(2, user.getPassword());
            ps.setString(3, user.getRole());
            ps.executeUpdate();
            user.setId(DatabaseManager.lastInsertId());
            user.setPassword("");
        } catch (SQLException e) {
            throw DatabaseException.safe("save user", e);
        }
    }

    public void updatePassword(int userId, String hash) {
        String sql = "UPDATE users SET password = ?, failed_attempts = 0, locked_until = 0 WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setString(1, hash);
            ps.setInt(2, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("update password", e);
        }
    }

    public void setLockout(int userId, int failures, long lockedUntil) {
        String sql = "UPDATE users SET failed_attempts = ?, locked_until = ? WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, failures);
            ps.setLong(2, lockedUntil);
            ps.setInt(3, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("update lockout", e);
        }
    }

    /** Login lookup. This is the only read that returns the password hash. */
    public AuthRow findAuth(String username) {
        String sql = "SELECT id, username, password, role, failed_attempts, locked_until, is_decoy "
            + "FROM users WHERE username = ? COLLATE NOCASE";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new AuthRow(
                    rs.getInt("id"),
                    rs.getString("username"),
                    rs.getString("password"),
                    rs.getString("role"),
                    rs.getInt("failed_attempts"),
                    rs.getLong("locked_until"),
                    rs.getInt("is_decoy") == 1);
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("find user", e);
        }
    }

    public User findByUsername(String username) {
        AuthRow row = findAuth(username);
        if (row == null) return null;
        return toUser(row.id, row.username, row.role);
    }

    public User findById(int id) {
        String sql = "SELECT id, username, role FROM users WHERE id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return toUser(rs.getInt("id"), rs.getString("username"), rs.getString("role"));
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("find user", e);
        }
    }

    public List<Student> findAllStudents() {
        List<Student> list = new ArrayList<>();
        String sql = "SELECT id, username FROM users WHERE role='STUDENT' ORDER BY username";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(new Student(rs.getInt("id"), rs.getString("username"), ""));
        } catch (SQLException e) {
            throw DatabaseException.safe("list students", e);
        }
        return list;
    }

    private User toUser(int id, String username, String role) {
        return "STUDENT".equals(role)
            ? new Student(id, username, "")
            : new Teacher(id, username, "");
    }
}
