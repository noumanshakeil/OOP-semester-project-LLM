package main.security;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import main.db.DatabaseManager;
import main.exceptions.DatabaseException;
import main.security.crypto.AesGcm;
import main.security.crypto.AppKeyStore;

/** Teacher authenticator secrets, encrypted under the master key. */
public final class TotpStore {

    private TotpStore() {}

    public static boolean enabled(int teacherId) {
        String sql = "SELECT 1 FROM teacher_totp WHERE teacher_id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, teacherId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("read authenticator", e);
        }
    }

    public static void enable(int teacherId, byte[] secret) {
        byte[] enc = AesGcm.encrypt(AppKeyStore.get().master, secret, aad(teacherId));
        String sql = "INSERT INTO teacher_totp (teacher_id, secret_enc) VALUES (?, ?) "
            + "ON CONFLICT(teacher_id) DO UPDATE SET secret_enc = excluded.secret_enc";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, teacherId);
            ps.setBytes(2, enc);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("save authenticator", e);
        }
    }

    public static void disable(int teacherId) {
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                "DELETE FROM teacher_totp WHERE teacher_id = ?")) {
            ps.setInt(1, teacherId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("remove authenticator", e);
        }
    }

    public static boolean verify(int teacherId, String code) {
        byte[] secret = load(teacherId);
        if (secret == null) return false;
        try {
            return Totp.verify(secret, code, System.currentTimeMillis());
        } finally {
            java.util.Arrays.fill(secret, (byte) 0);
        }
    }

    private static byte[] load(int teacherId) {
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(
                "SELECT secret_enc FROM teacher_totp WHERE teacher_id = ?")) {
            ps.setInt(1, teacherId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return AesGcm.decrypt(AppKeyStore.get().master, rs.getBytes(1), aad(teacherId));
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("read authenticator", e);
        }
    }

    private static byte[] aad(int teacherId) {
        return new Canonical().putString("totp").putInt(teacherId).toByteArray();
    }
}
