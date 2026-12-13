package main.security.auth;

import at.favre.lib.crypto.bcrypt.BCrypt;

/** bcrypt cost 12. Non-bcrypt stored values never match and never throw. */
public final class PasswordHasher {

    public static final int COST = 12;

    private static volatile String dummy;

    public PasswordHasher() {
        if (dummy == null) {
            dummy = BCrypt.withDefaults().hashToString(COST, "not-a-real-password".toCharArray());
        }
    }

    public String hash(char[] password) {
        return BCrypt.withDefaults().hashToString(COST, password == null ? new char[0] : password);
    }

    public boolean matches(char[] password, String stored) {
        char[] pw = password == null ? new char[0] : password;
        String use = (stored != null && stored.startsWith("$2")) ? stored : dummy;
        boolean ok = BCrypt.verifyer().verify(pw, use).verified;
        return ok && stored != null && stored.startsWith("$2");
    }
}
