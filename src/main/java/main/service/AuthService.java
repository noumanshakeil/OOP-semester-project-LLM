package main.service;

import main.dao.UserDAO;
import main.db.DatabaseManager;
import main.exceptions.AuthenticationException;
import main.exceptions.AuthorizationException;
import main.exceptions.InvalidInputException;
import main.exceptions.LockoutException;
import main.exceptions.TotpChallengeException;
import main.model.Student;
import main.model.Teacher;
import main.model.User;
import main.security.audit.AuditEventType;
import main.security.audit.AuditLog;
import main.security.auth.KeystrokeDynamics;
import main.security.auth.KeystrokeSample;
import main.security.auth.LockoutPolicy;
import main.security.auth.PasswordHasher;
import main.security.authz.RiskLevel;
import main.security.authz.Session;
import main.security.Honeypot;
import main.security.TotpStore;
import main.security.crypto.AppKeyStore;
import main.security.crypto.ResultSigner;
import main.security.crypto.TeacherKeyVault;
import main.utils.SecurityUtil;
import main.utils.Validator;

public class AuthService {

    private static final String GENERIC = "Invalid username or password.";
    private static final String LOCKED = "This account is temporarily locked. Try again later.";

    private final UserDAO users = new UserDAO();
    private final PasswordHasher hasher = new PasswordHasher();
    private final AuditLog audit = new AuditLog();
    private final TeacherKeyVault vault = new TeacherKeyVault();
    private final KeystrokeDynamics keystroke = new KeystrokeDynamics();

    public Session login(String username, char[] password) {
        return login(username, password, KeystrokeSample.absent());
    }

    public Session login(String username, char[] password, KeystrokeSample sample) {
        return login(username, password, sample, null);
    }

    public Session login(String username, char[] password, KeystrokeSample sample, String totpCode) {
        if (password == null) password = new char[0];
        try {
            if (username == null || username.isBlank() || password.length == 0) {
                hasher.matches(password, null);
                fail(null, username, false, 0);
            }
            UserDAO.AuthRow row = users.findAuth(username.trim());
            if (row != null && row.decoy) {
                hasher.matches(password, row.passwordHash);
                Honeypot.noteLogin();
                throw new AuthenticationException(GENERIC);
            }
            if (row == null) {
                hasher.matches(password, null);
                fail(null, username, false, 0);
            }
            long now = System.currentTimeMillis();
            if (row.lockedUntil > now) {
                hasher.matches(password, row.passwordHash);
                fail(row, username, true, row.lockedUntil);
            }
            if (!hasher.matches(password, row.passwordHash)) {
                int failures = row.failures + 1;
                if (failures >= LockoutPolicy.THRESHOLD) {
                    long until = now + LockoutPolicy.delayMillis(failures);
                    users.setLockout(row.id, failures, until);
                    fail(row, username, true, until);
                }
                users.setLockout(row.id, failures, 0);
                fail(row, username, false, 0);
            }
            users.setLockout(row.id, 0, 0);

            if ("TEACHER".equals(row.role) && TotpStore.enabled(row.id)) {
                if (totpCode == null || totpCode.isBlank()) {
                    throw new TotpChallengeException();
                }
                if (!TotpStore.verify(row.id, totpCode)) {
                    failCode(row);
                }
            }

            java.security.PrivateKey signing = null;
            java.security.PublicKey pub = null;
            if ("TEACHER".equals(row.role)) {
                signing = vault.unlock(row.id, password);
                pub = vault.trustedPublic(row.id);
            }

            RiskLevel risk = keystroke.assessAndUpdate(row.id, sample);
            if (risk == RiskLevel.HIGH) {
                users.setLockout(row.id, LockoutPolicy.THRESHOLD, now + 60_000L);
                DatabaseManager.tx(() -> audit.append(AuditEventType.KEYSTROKE_ALERT, null,
                    "user=" + row.id + ";signal=high"));
                DatabaseManager.tx(() -> audit.append(AuditEventType.LOCKOUT, null,
                    "user=" + row.id + ";reason=keystroke"));
                throw new LockoutException(
                    "Sign-in blocked by a behavioural check. Try again later.",
                    now + 60_000L);
            }
            if (risk == RiskLevel.MEDIUM) {
                String signal = sample != null && sample.kind == KeystrokeSample.Kind.PASTED
                    ? "paste" : "medium";
                DatabaseManager.tx(() -> audit.append(AuditEventType.KEYSTROKE_ALERT, null,
                    "user=" + row.id + ";signal=" + signal));
            }

            Session session = new Session(row.id, row.username, row.role, risk, signing, pub);
            DatabaseManager.tx(() -> audit.append(AuditEventType.LOGIN_SUCCESS, session, "ok"));
            if (session.isTeacher()) {
                try {
                    new ResultSigner().countersignOwned(session);
                } catch (RuntimeException ex) {
                    System.err.println("[SIGN] Countersign skipped: " + ex.getMessage());
                }
            }
            return session;
        } finally {
            SecurityUtil.wipe(password);
        }
    }

    public void signup(String username, char[] password, String role, String inviteCode) {
        if (password == null) password = new char[0];
        String pwText = new String(password);
        try {
            Validator.username(username);
            Validator.password(pwText, username);
            Validator.role(role);
            if ("TEACHER".equals(role) && !AppKeyStore.inviteMatches(inviteCode)) {
                DatabaseManager.tx(() -> audit.append(AuditEventType.ACCESS_DENIED, null,
                    "teacher signup without invite; user=" + username));
                throw new InvalidInputException("A valid teacher invite code is required.");
            }
            if (users.findByUsername(username) != null) {
                throw new InvalidInputException("That username is already taken.");
            }
            String hash = hasher.hash(password);
            User user = "STUDENT".equals(role)
                ? new Student(0, username, hash)
                : new Teacher(0, username, hash);
            char[] pwCopy = password.clone();
            try {
                DatabaseManager.tx(() -> {
                    users.save(user);
                    if ("TEACHER".equals(role)) vault.create(user.getId(), pwCopy);
                    Session actor = new Session(user.getId(), username, role, RiskLevel.LOW, null, null);
                    audit.append(AuditEventType.SIGNUP, actor, "role=" + role);
                });
            } finally {
                SecurityUtil.wipe(pwCopy);
            }
        } finally {
            SecurityUtil.wipe(password);
        }
    }

    public void changePassword(Session session, char[] current, char[] next) {
        if (session == null) throw new AuthenticationException(GENERIC);
        if (current == null) current = new char[0];
        if (next == null) next = new char[0];
        String nextText = new String(next);
        try {
            Validator.password(nextText, session.username());
            UserDAO.AuthRow row = users.findAuth(session.username());
            if (row == null || row.id != session.userId() || !hasher.matches(current, row.passwordHash)) {
                throw new AuthenticationException("Current password is incorrect.");
            }
            String hash = hasher.hash(next);
            char[] oldCopy = current.clone();
            char[] newCopy = next.clone();
            try {
                DatabaseManager.tx(() -> {
                    users.updatePassword(session.userId(), hash);
                    if (session.isTeacher()) vault.rewrap(session.userId(), oldCopy, newCopy);
                    audit.append(AuditEventType.PASSWORD_CHANGE, session, "rekeyed=" + session.isTeacher());
                });
            } finally {
                SecurityUtil.wipe(oldCopy);
                SecurityUtil.wipe(newCopy);
            }
        } finally {
            SecurityUtil.wipe(current);
            SecurityUtil.wipe(next);
        }
    }

    public String regenerateInvite(Session session) {
        if (session == null || !session.isTeacher()) {
            throw new AuthorizationException("Access denied.");
        }
        String code = AppKeyStore.regenerateInvite();
        DatabaseManager.tx(() -> audit.append(AuditEventType.INVITE_REGENERATE, session, "replaced"));
        return code;
    }

    public void enrolTotp(Session session, byte[] secret, String code) {
        if (session == null || !session.isTeacher()) {
            throw new AuthorizationException("Access denied.");
        }
        if (!main.security.Totp.verify(secret, code, System.currentTimeMillis())) {
            throw new InvalidInputException("That code did not match. Check the clock and try again.");
        }
        TotpStore.enable(session.userId(), secret);
        DatabaseManager.tx(() -> audit.append(AuditEventType.TOTP_ENROL, session, "enabled"));
    }

    public void disableTotp(Session session, char[] password) {
        if (session == null || !session.isTeacher()) {
            throw new AuthorizationException("Access denied.");
        }
        if (password == null) password = new char[0];
        try {
            UserDAO.AuthRow row = users.findAuth(session.username());
            if (row == null || row.id != session.userId() || !hasher.matches(password, row.passwordHash)) {
                throw new AuthenticationException("Current password is incorrect.");
            }
            TotpStore.disable(session.userId());
            DatabaseManager.tx(() -> audit.append(AuditEventType.TOTP_DISABLE, session, "disabled"));
        } finally {
            main.utils.SecurityUtil.wipe(password);
        }
    }

    private void failCode(UserDAO.AuthRow row) {
        int failures = DatabaseManager.queryInt(
            "SELECT failed_attempts FROM users WHERE id = ?", row.id) + 1;
        long now = System.currentTimeMillis();
        if (failures >= LockoutPolicy.THRESHOLD) {
            long until = now + LockoutPolicy.delayMillis(failures);
            users.setLockout(row.id, failures, until);
            DatabaseManager.tx(() -> audit.append(AuditEventType.LOCKOUT, null, "id=" + row.id + ";totp"));
            throw new LockoutException(LOCKED, until);
        }
        users.setLockout(row.id, failures, 0);
        DatabaseManager.tx(() -> audit.append(AuditEventType.LOGIN_FAILURE, null, "id=" + row.id + ";totp"));
        throw new AuthenticationException("Invalid authentication code.");
    }

    private void fail(UserDAO.AuthRow row, String username, boolean locked, long lockedUntil) {
        String who = row == null ? "unknown" : ("id=" + row.id);
        DatabaseManager.tx(() -> audit.append(
            locked ? AuditEventType.LOCKOUT : AuditEventType.LOGIN_FAILURE,
            null, who + ";name=" + (username == null ? "" : username.trim())));
        if (locked) throw new LockoutException(LOCKED, lockedUntil);
        throw new AuthenticationException(GENERIC);
    }
}
