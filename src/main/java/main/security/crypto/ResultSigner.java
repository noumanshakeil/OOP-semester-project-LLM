package main.security.crypto;

import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.util.List;
import main.dao.AttemptDAO;
import main.exceptions.IntegrityException;
import main.security.Canonical;
import main.security.audit.AuditEventType;
import main.security.audit.AuditLog;
import main.security.authz.Session;
import main.security.exam.AttemptCheck;
import main.utils.SecurityUtil;

/**
 * Signs an attempt over a canonical encoding of identity, per-question
 * marks, totals, violations, timestamp, and the audit-chain HMAC.
 * Auto-graded submissions are signed immediately with the system key
 * (so a database edit is detectable before a teacher logs in). When the
 * quiz owner next unlocks their key, intact system signatures are
 * countersigned. A failed system signature is never re-signed.
 */
public final class ResultSigner {

    private final AttemptDAO attempts = new AttemptDAO();
    private final TeacherKeyVault vault = new TeacherKeyVault();
    private final AuditLog audit = new AuditLog();

    public void signSystem(int attemptId, long auditSeq, byte[] chainHmac) {
        AttemptDAO.Header header = attempts.header(attemptId);
        byte[] payload = payload(header, attempts.answers(attemptId), chainHmac);
        attempts.saveSignature(attemptId, AppKeyStore.signSystem(payload), "SYSTEM", 0, auditSeq, chainHmac);
    }

    public void signTeacher(Session teacher, int attemptId, long auditSeq, byte[] chainHmac) {
        if (teacher == null || teacher.teacherPrivate() == null) {
            throw new IntegrityException("The teacher signing key is not unlocked.");
        }
        AttemptDAO.Header header = attempts.header(attemptId);
        byte[] payload = payload(header, attempts.answers(attemptId), chainHmac);
        byte[] sig = TeacherKeyVault.sign(teacher.teacherPrivate(), payload);
        attempts.saveSignature(attemptId, sig, "TEACHER", teacher.userId(), auditSeq, chainHmac);
    }

    public AttemptCheck verify(int attemptId) {
        AttemptDAO.Header header = attempts.header(attemptId);
        if (header == null) {
            return new AttemptCheck(attemptId, false, "", "Attempt not found.", "—");
        }
        String fp = SecurityUtil.fingerprint(header.signature);
        if (header.signature == null || header.chainHmac == null) {
            return new AttemptCheck(attemptId, false, header.signerType, "Unsigned result.", fp);
        }
        byte[] payload = payload(header, attempts.answers(attemptId), header.chainHmac);
        try {
            if ("SYSTEM".equals(header.signerType)) {
                boolean ok = AppKeyStore.verifySystem(payload, header.signature);
                return new AttemptCheck(attemptId, ok, "SYSTEM",
                    ok ? "Valid system signature (awaiting teacher countersignature)."
                       : "System signature does not match this row.", fp);
            }
            if ("TEACHER".equals(header.signerType)) {
                PublicKey pub = vault.trustedPublic(header.signerId);
                boolean ok = TeacherKeyVault.verify(pub, payload, header.signature);
                return new AttemptCheck(attemptId, ok, "TEACHER",
                    ok ? "Valid teacher signature." : "Teacher signature does not match this row.", fp);
            }
        } catch (IntegrityException e) {
            return new AttemptCheck(attemptId, false, header.signerType,
                "Signing key failed its own integrity check.", fp);
        }
        return new AttemptCheck(attemptId, false, header.signerType, "Unknown signer.", fp);
    }

    /** Countersign intact, fully graded system signatures for this teacher's quizzes. */
    public int countersignOwned(Session teacher) {
        int signed = 0;
        for (int id : attempts.systemSignedFinal(teacher.userId())) {
            AttemptCheck check = verify(id);
            if (!check.valid) {
                audit.append(AuditEventType.GRADING, teacher, "refused countersign attempt=" + id);
                continue;
            }
            main.db.DatabaseManager.tx(() -> {
                AuditLog.Entry entry = audit.append(AuditEventType.COUNTERSIGN, teacher, "attempt=" + id);
                signTeacher(teacher, id, entry.seq, entry.hmac);
            });
            signed++;
        }
        return signed;
    }

    static byte[] payload(AttemptDAO.Header header, List<AttemptDAO.GradedAnswer> answers, byte[] chainHmac) {
        Canonical c = new Canonical()
            .putString("QSX-ATTEMPT-v1")
            .putInt(header.id)
            .putInt(header.studentId)
            .putInt(header.quizId)
            .putInt(header.score)
            .putInt(header.total)
            .putInt(header.pending)
            .putInt(header.violations)
            .putLong(header.attemptedAt)
            .putInt(answers.size());
        for (AttemptDAO.GradedAnswer a : answers) {
            c.putInt(a.questionId)
                .putInt(a.manualScore)
                .putBytes(SecurityUtil.sha256(a.text.getBytes(StandardCharsets.UTF_8)));
        }
        c.putBytes(chainHmac == null ? new byte[32] : chainHmac);
        return c.toByteArray();
    }
}
