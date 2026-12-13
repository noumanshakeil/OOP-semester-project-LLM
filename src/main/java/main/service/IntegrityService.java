package main.service;

import main.db.DatabaseManager;
import main.model.AttemptRecord;
import main.security.audit.AuditEventType;
import main.security.audit.AuditLog;
import main.security.audit.ChainReport;
import main.security.audit.IntegrityStatus;
import main.security.authz.Authorizer;
import main.security.authz.Session;
import main.security.crypto.ResultSigner;
import main.security.exam.AttemptCheck;
import java.util.ArrayList;
import java.util.List;

public class IntegrityService {

    private final Authorizer authz = new Authorizer();
    private final AuditLog audit = new AuditLog();
    private final ResultSigner signer = new ResultSigner();

    public List<AuditLog.Preview> chain(Session session) {
        authz.requireTeacher(session);
        return audit.preview();
    }

    public ChainReport verifyChain(Session session) {
        authz.requireTeacher(session);
        ChainReport report = audit.verify();
        IntegrityStatus.remember(report);
        DatabaseManager.tx(() -> audit.append(AuditEventType.VERIFICATION_RUN, session,
            report.ok ? "ok;entries=" + report.entries
                      : "bad;seq=" + report.firstBadSeq + ";" + report.reason));
        return report;
    }

    /** Verification that does not append, used at startup and by the CLI. */
    public ChainReport verifyQuiet() {
        ChainReport report = audit.verify();
        IntegrityStatus.remember(report);
        return report;
    }

    public List<AttemptCheck> invalidResults(Session session) {
        authz.requireTeacher(session);
        List<AttemptCheck> bad = new ArrayList<>();
        for (AttemptRecord record : new AttemptService().attemptsForTeacher(session)) {
            AttemptCheck check = signer.verify(record.getId());
            if (!check.valid) bad.add(check);
        }
        return bad;
    }

    public AttemptCheck checkReceipt(Session session, int attemptId) {
        authz.requireTeacher(session);
        AttemptCheck check = signer.verify(attemptId);
        DatabaseManager.tx(() -> audit.append(AuditEventType.VERIFICATION_RUN, session,
            "receipt attempt=" + attemptId + ";valid=" + check.valid));
        return check;
    }

    public List<AttemptRecord> ownedAttempts(Session session) {
        return new AttemptService().attemptsForTeacher(session);
    }
}
