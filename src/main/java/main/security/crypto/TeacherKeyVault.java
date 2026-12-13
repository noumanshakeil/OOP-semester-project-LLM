package main.security.crypto;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import main.db.DatabaseManager;
import main.exceptions.DatabaseException;
import main.exceptions.IntegrityException;
import main.security.Canonical;
import main.utils.SecurityUtil;

/**
 * Per-teacher Ed25519 key. The private key is encrypted under a key derived
 * from the teacher's password (PBKDF2-HMAC-SHA256 + AES-GCM) and is only
 * unwrapped into the {@link main.security.authz.Session} at login.
 * The public key is signed by the system key so a database-only attacker
 * cannot swap in a key of their own.
 */
public final class TeacherKeyVault {

    public static final int ITERATIONS = 120_000;

    public void create(int teacherId, char[] password) {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("Ed25519");
            KeyPair kp = kpg.generateKeyPair();
            byte[] pub = kp.getPublic().getEncoded();
            byte[] pubSig = AppKeyStore.signSystem(publicCanonical(teacherId, pub));
            byte[] salt = SecurityUtil.randomBytes(16);
            byte[] wrapped = AesGcm.encrypt(derive(password, salt, ITERATIONS),
                kp.getPrivate().getEncoded(), aad(teacherId));
            String sql = "INSERT INTO teacher_keys (teacher_id, public_key, pubkey_sig, wrapped_private, salt, kdf_iters) "
                + "VALUES (?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
                ps.setInt(1, teacherId);
                ps.setBytes(2, pub);
                ps.setBytes(3, pubSig);
                ps.setBytes(4, wrapped);
                ps.setBytes(5, salt);
                ps.setInt(6, ITERATIONS);
                ps.executeUpdate();
            }
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not create the teacher signing key.", e);
        } catch (SQLException e) {
            throw DatabaseException.safe("store teacher key", e);
        }
    }

    public PrivateKey unlock(int teacherId, char[] password) {
        Row row = load(teacherId);
        if (row == null) throw new IntegrityException("This teacher has no signing key.");
        assertPublicTrusted(teacherId, row);
        try {
            byte[] pkcs8 = AesGcm.decrypt(derive(password, row.salt, row.iters), row.wrapped, aad(teacherId));
            return KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
        } catch (GeneralSecurityException e) {
            throw new IntegrityException("Stored data failed an integrity check.", e);
        }
    }

    public void rewrap(int teacherId, char[] oldPassword, char[] newPassword) {
        PrivateKey key = unlock(teacherId, oldPassword);
        byte[] salt = SecurityUtil.randomBytes(16);
        byte[] wrapped = AesGcm.encrypt(derive(newPassword, salt, ITERATIONS), key.getEncoded(), aad(teacherId));
        String sql = "UPDATE teacher_keys SET wrapped_private = ?, salt = ?, kdf_iters = ? WHERE teacher_id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setBytes(1, wrapped);
            ps.setBytes(2, salt);
            ps.setInt(3, ITERATIONS);
            ps.setInt(4, teacherId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("rewrap teacher key", e);
        }
    }

    /** Public key, but only if the system key still endorses it. */
    public PublicKey trustedPublic(int teacherId) {
        Row row = load(teacherId);
        if (row == null) return null;
        assertPublicTrusted(teacherId, row);
        try {
            return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(row.pub));
        } catch (GeneralSecurityException e) {
            throw new IntegrityException("Stored data failed an integrity check.", e);
        }
    }

    public static boolean verify(PublicKey key, byte[] payload, byte[] signature) {
        if (key == null || signature == null) return false;
        try {
            Signature sig = Signature.getInstance("Ed25519");
            sig.initVerify(key);
            sig.update(payload);
            return sig.verify(signature);
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    public static byte[] sign(PrivateKey key, byte[] payload) {
        try {
            Signature sig = Signature.getInstance("Ed25519");
            sig.initSign(key);
            sig.update(payload);
            return sig.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Ed25519 signing failed.", e);
        }
    }

    private void assertPublicTrusted(int teacherId, Row row) {
        if (!AppKeyStore.verifySystem(publicCanonical(teacherId, row.pub), row.pubSig)) {
            throw new IntegrityException("Stored data failed an integrity check.");
        }
    }

    private static byte[] publicCanonical(int teacherId, byte[] pub) {
        return new Canonical().putString("teacher-pub").putInt(teacherId).putBytes(pub).toByteArray();
    }

    private static byte[] aad(int teacherId) {
        return new Canonical().putString("teacher-ed25519").putInt(teacherId).toByteArray();
    }

    private static SecretKey derive(char[] password, byte[] salt, int iters) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password, salt, iters, 256);
            byte[] raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            spec.clearPassword();
            return new SecretKeySpec(raw, "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 is required.", e);
        }
    }

    private Row load(int teacherId) {
        String sql = "SELECT public_key, pubkey_sig, wrapped_private, salt, kdf_iters FROM teacher_keys WHERE teacher_id = ?";
        try (PreparedStatement ps = DatabaseManager.get().prepareStatement(sql)) {
            ps.setInt(1, teacherId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new Row(rs.getBytes(1), rs.getBytes(2), rs.getBytes(3), rs.getBytes(4), rs.getInt(5));
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("read teacher key", e);
        }
    }

    private static final class Row {
        final byte[] pub, pubSig, wrapped, salt;
        final int iters;
        Row(byte[] pub, byte[] pubSig, byte[] wrapped, byte[] salt, int iters) {
            this.pub = pub;
            this.pubSig = pubSig;
            this.wrapped = wrapped;
            this.salt = salt;
            this.iters = iters;
        }
    }
}
