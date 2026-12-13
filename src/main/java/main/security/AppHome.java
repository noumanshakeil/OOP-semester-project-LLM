package main.security;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Set;

/**
 * Application data directory, separate from the SQLite file's siblings
 * only in the sense that the keystore, anchor, and invite config live
 * here and the database file does too — but the keys are not inside the
 * database. Override with {@code -Dquizsecurex.home=} for tests.
 */
public final class AppHome {

    private AppHome() {}

    public static Path dir() {
        String override = System.getProperty("quizsecurex.home");
        Path dir = (override == null || override.isBlank())
            ? Path.of(System.getProperty("user.home"), ".quizsecurex")
            : Path.of(override);
        try {
            Files.createDirectories(dir);
            restrict(dir);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot create the application data directory.", e);
        }
        return dir;
    }

    public static Path database() { return dir().resolve("quizpro.db"); }
    public static Path keystore() { return dir().resolve("quizsecurex.p12"); }
    public static Path keystoreSecret() { return dir().resolve("keystore.secret"); }
    public static Path systemPublic() { return dir().resolve("system.pub"); }
    public static Path anchor() { return dir().resolve("audit.anchor"); }
    public static Path config() { return dir().resolve("config.properties"); }

    public static void restrict(Path path) {
        try {
            Set<PosixFilePermission> perms = EnumSet.of(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE);
            if (Files.isDirectory(path)) perms.add(PosixFilePermission.OWNER_EXECUTE);
            Files.setPosixFilePermissions(path, perms);
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows has no POSIX bits. The directory still sits outside the DB file.
        }
    }
}
