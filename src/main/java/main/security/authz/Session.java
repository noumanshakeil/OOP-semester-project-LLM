package main.security.authz;

import java.security.PrivateKey;
import java.security.PublicKey;
import main.model.Student;
import main.model.Teacher;
import main.utils.SecurityUtil;

/**
 * Created only by {@link main.service.AuthService#login}. Holds the
 * caller's identity and, for a teacher, the unlocked Ed25519 key.
 * The password is not retained.
 */
public final class Session {

    private final int userId;
    private final String username;
    private final String role;
    private final byte[] nonce;
    private final long createdAt;
    private final RiskLevel risk;
    private PrivateKey teacherPrivate;
    private PublicKey teacherPublic;

    public Session(int userId, String username, String role, RiskLevel risk,
                   PrivateKey teacherPrivate, PublicKey teacherPublic) {
        this.userId = userId;
        this.username = username;
        this.role = role;
        this.nonce = SecurityUtil.randomBytes(16);
        this.createdAt = System.currentTimeMillis();
        this.risk = risk == null ? RiskLevel.LOW : risk;
        this.teacherPrivate = teacherPrivate;
        this.teacherPublic = teacherPublic;
    }

    public int userId() { return userId; }
    public String username() { return username; }
    public String role() { return role; }
    public long createdAt() { return createdAt; }
    public RiskLevel risk() { return risk; }
    public boolean isTeacher() { return "TEACHER".equals(role); }
    public boolean isStudent() { return "STUDENT".equals(role); }
    public PrivateKey teacherPrivate() { return teacherPrivate; }
    public PublicKey teacherPublic() { return teacherPublic; }

    public Student asStudent() {
        return new Student(userId, username, "");
    }

    public Teacher asTeacher() {
        return new Teacher(userId, username, "");
    }

    public void clearSecrets() {
        teacherPrivate = null;
        teacherPublic = null;
    }

    @Override public String toString() {
        return role + ":" + username + ":" + SecurityUtil.fingerprint(nonce);
    }
}
