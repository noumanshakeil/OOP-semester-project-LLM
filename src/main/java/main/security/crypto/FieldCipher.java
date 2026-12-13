package main.security.crypto;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import main.security.Canonical;

/**
 * Envelope encryption for quiz content.
 * Each quiz has a random AES-256 data key, wrapped by the master key.
 * Each field is AES-GCM with a fresh 12-byte IV and AAD bound to
 * quiz id + question id + field name, so a ciphertext cannot be
 * swapped onto a different question or column.
 */
public final class FieldCipher {

    private static final String PREFIX = "QSX1:";

    private FieldCipher() {}

    public static byte[] wrapDek(int quizId, SecretKey dek) {
        byte[] aad = new Canonical().putString("quiz-dek").putInt(quizId).toByteArray();
        return AesGcm.encrypt(AppKeyStore.get().master, dek.getEncoded(), aad);
    }

    public static SecretKey unwrapDek(int quizId, byte[] wrapped) {
        byte[] aad = new Canonical().putString("quiz-dek").putInt(quizId).toByteArray();
        byte[] raw = AesGcm.decrypt(AppKeyStore.get().master, wrapped, aad);
        return new SecretKeySpec(raw, "AES");
    }

    public static String seal(SecretKey dek, int quizId, int questionId, String field, String plaintext) {
        byte[] aad = fieldAad(quizId, questionId, field);
        byte[] ct = AesGcm.encrypt(dek, (plaintext == null ? "" : plaintext).getBytes(StandardCharsets.UTF_8), aad);
        return PREFIX + Base64.getEncoder().encodeToString(ct);
    }

    public static String open(SecretKey dek, int quizId, int questionId, String field, String stored) {
        if (stored == null) return null;
        if (!stored.startsWith(PREFIX)) {
            // Legacy plaintext row. Do not crash; new writes are always sealed.
            return stored;
        }
        byte[] packed = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
        byte[] pt = AesGcm.decrypt(dek, packed, fieldAad(quizId, questionId, field));
        return new String(pt, StandardCharsets.UTF_8);
    }

    public static byte[] fieldAad(int quizId, int questionId, String field) {
        return new Canonical().putInt(quizId).putInt(questionId).putString(field).toByteArray();
    }
}
