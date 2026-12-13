package main.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import main.exceptions.DatabaseException;
import main.security.AppHome;
import main.security.audit.AuditAnchor;
import main.security.crypto.AppKeyStore;

public class DatabaseManager {

    private static Connection connection;

    public static synchronized void initialize() {
        try {
            if (connection != null && !connection.isClosed()) return;
            AppKeyStore.get();
            Class.forName("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + AppHome.database());
            execute("PRAGMA journal_mode=WAL;");
            execute("PRAGMA foreign_keys=ON;");
            execute("PRAGMA synchronous=FULL;");
            createTables();
            migrateSchema();
            AuditAnchor.ensureGenesis();
            main.security.Honeypot.ensure();
            System.out.println("[DB] Initialized — " + AppHome.database());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(
                "SQLite driver not found. Build with Maven so sqlite-jdbc is on the classpath.", e);
        } catch (SQLException e) {
            throw DatabaseException.safe("initialize", e);
        }
    }

    public static synchronized void resetForTests() {
        close();
        AppKeyStore.reset();
    }

    public static Connection get() {
        try {
            if (connection == null || connection.isClosed()) initialize();
            return connection;
        } catch (SQLException e) {
            throw DatabaseException.safe("connection", e);
        }
    }

    public static void close() {
        try {
            if (connection != null && !connection.isClosed()) {
                if (!connection.getAutoCommit()) {
                    connection.rollback();
                    connection.setAutoCommit(true);
                }
                connection.close();
            }
        } catch (SQLException ignored) {
        } finally {
            connection = null;
        }
    }

    /**
     * Run {@code work} in one transaction. After a successful commit the
     * audit anchor is refreshed, so a crash cannot hide a truncated log
     * behind a stale anchor for long, and a crash before the anchor write
     * is repaired on the next verification (the chain is still valid).
     */
    public static void tx(Runnable work) {
        Connection c = get();
        boolean started = false;
        try {
            if (c.getAutoCommit()) {
                c.setAutoCommit(false);
                started = true;
            }
            work.run();
            if (started) {
                c.commit();
                c.setAutoCommit(true);
                AuditAnchor.syncFromDatabase();
            }
        } catch (RuntimeException e) {
            rollbackQuiet(c, started);
            throw e;
        } catch (SQLException e) {
            rollbackQuiet(c, started);
            throw DatabaseException.safe("transaction", e);
        }
    }

    private static void rollbackQuiet(Connection c, boolean started) {
        if (!started) return;
        try { c.rollback(); } catch (SQLException ignored) {}
        try { c.setAutoCommit(true); } catch (SQLException ignored) {}
    }

    private static void createTables() throws SQLException {
        execute(
            "CREATE TABLE IF NOT EXISTS users (" +
            "    id              INTEGER PRIMARY KEY AUTOINCREMENT," +
            "    username        TEXT    NOT NULL UNIQUE," +
            "    password        TEXT    NOT NULL," +
            "    role            TEXT    NOT NULL CHECK(role IN ('STUDENT','TEACHER'))," +
            "    failed_attempts INTEGER NOT NULL DEFAULT 0," +
            "    locked_until    INTEGER NOT NULL DEFAULT 0," +
            "    is_decoy        INTEGER NOT NULL DEFAULT 0" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS classes (" +
            "    id         INTEGER PRIMARY KEY AUTOINCREMENT," +
            "    name       TEXT    NOT NULL," +
            "    teacher_id INTEGER NOT NULL," +
            "    FOREIGN KEY (teacher_id) REFERENCES users(id)" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS class_students (" +
            "    class_id   INTEGER NOT NULL," +
            "    student_id INTEGER NOT NULL," +
            "    PRIMARY KEY (class_id, student_id)," +
            "    FOREIGN KEY (class_id)   REFERENCES classes(id)," +
            "    FOREIGN KEY (student_id) REFERENCES users(id)" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS quizzes (" +
            "    id                 INTEGER PRIMARY KEY AUTOINCREMENT," +
            "    title              TEXT    NOT NULL," +
            "    class_id           INTEGER NOT NULL DEFAULT 0," +
            "    owner_id           INTEGER NOT NULL DEFAULT 0," +
            "    time_limit_seconds INTEGER NOT NULL DEFAULT 120," +
            "    opens_at           INTEGER NOT NULL DEFAULT 0," +
            "    closes_at          INTEGER NOT NULL DEFAULT 0," +
            "    is_decoy           INTEGER NOT NULL DEFAULT 0" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS class_quizzes (" +
            "    class_id INTEGER NOT NULL," +
            "    quiz_id  INTEGER NOT NULL," +
            "    PRIMARY KEY (class_id, quiz_id)," +
            "    FOREIGN KEY (class_id) REFERENCES classes(id)," +
            "    FOREIGN KEY (quiz_id)  REFERENCES quizzes(id)" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS questions (" +
            "    id             INTEGER PRIMARY KEY AUTOINCREMENT," +
            "    quiz_id        INTEGER NOT NULL," +
            "    position       INTEGER NOT NULL," +
            "    type           TEXT    NOT NULL CHECK(type IN ('MCQ','SUBJECTIVE'))," +
            "    question_text  TEXT    NOT NULL," +
            "    marks          INTEGER NOT NULL," +
            "    correct_answer TEXT," +
            "    FOREIGN KEY (quiz_id) REFERENCES quizzes(id)" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS question_options (" +
            "    id          INTEGER PRIMARY KEY AUTOINCREMENT," +
            "    question_id INTEGER NOT NULL," +
            "    position    INTEGER NOT NULL," +
            "    option_text TEXT    NOT NULL," +
            "    FOREIGN KEY (question_id) REFERENCES questions(id)" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS attempts (" +
            "    id            INTEGER PRIMARY KEY AUTOINCREMENT," +
            "    student_id    INTEGER NOT NULL," +
            "    quiz_id       INTEGER NOT NULL," +
            "    score         INTEGER NOT NULL," +
            "    total_marks   INTEGER NOT NULL," +
            "    pending_marks INTEGER NOT NULL DEFAULT 0," +
            "    violations    INTEGER NOT NULL DEFAULT 0," +
            "    attempted_at  INTEGER NOT NULL," +
            "    signature     BLOB," +
            "    signer_type   TEXT    NOT NULL DEFAULT ''," +
            "    signer_id     INTEGER NOT NULL DEFAULT 0," +
            "    audit_seq     INTEGER NOT NULL DEFAULT 0," +
            "    chain_hmac    BLOB," +
            "    anomaly_notes TEXT    NOT NULL DEFAULT ''," +
            "    FOREIGN KEY (student_id) REFERENCES users(id)," +
            "    FOREIGN KEY (quiz_id)    REFERENCES quizzes(id)" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS attempt_answers (" +
            "    id           INTEGER PRIMARY KEY AUTOINCREMENT," +
            "    attempt_id   INTEGER NOT NULL," +
            "    question_id  INTEGER NOT NULL," +
            "    answer_text  TEXT    NOT NULL DEFAULT ''," +
            "    manual_score INTEGER NOT NULL DEFAULT -1," +
            "    FOREIGN KEY (attempt_id)  REFERENCES attempts(id)," +
            "    FOREIGN KEY (question_id) REFERENCES questions(id)" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS teacher_keys (" +
            "    teacher_id      INTEGER PRIMARY KEY," +
            "    public_key      BLOB NOT NULL," +
            "    pubkey_sig      BLOB NOT NULL," +
            "    wrapped_private BLOB NOT NULL," +
            "    salt            BLOB NOT NULL," +
            "    kdf_iters       INTEGER NOT NULL," +
            "    FOREIGN KEY (teacher_id) REFERENCES users(id)" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS quiz_keys (" +
            "    quiz_id     INTEGER PRIMARY KEY," +
            "    wrapped_dek BLOB NOT NULL," +
            "    FOREIGN KEY (quiz_id) REFERENCES quizzes(id)" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS exam_sessions (" +
            "    token          BLOB PRIMARY KEY," +
            "    student_id     INTEGER NOT NULL," +
            "    quiz_id        INTEGER NOT NULL," +
            "    issued_at      INTEGER NOT NULL," +
            "    expires_at     INTEGER NOT NULL," +
            "    used           INTEGER NOT NULL DEFAULT 0," +
            "    violations     INTEGER NOT NULL DEFAULT 0," +
            "    seed           BLOB NOT NULL," +
            "    question_order TEXT NOT NULL," +
            "    option_order   TEXT NOT NULL," +
            "    FOREIGN KEY (student_id) REFERENCES users(id)," +
            "    FOREIGN KEY (quiz_id)    REFERENCES quizzes(id)" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS audit_log (" +
            "    seq        INTEGER PRIMARY KEY," +
            "    ts         INTEGER NOT NULL," +
            "    actor_id   INTEGER NOT NULL DEFAULT 0," +
            "    actor_role TEXT    NOT NULL DEFAULT ''," +
            "    event_type TEXT    NOT NULL," +
            "    details    TEXT    NOT NULL DEFAULT ''," +
            "    prev_hmac  BLOB    NOT NULL," +
            "    hmac       BLOB    NOT NULL" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS keystroke_profiles (" +
            "    user_id   INTEGER PRIMARY KEY," +
            "    samples   INTEGER NOT NULL," +
            "    stats_enc BLOB    NOT NULL," +
            "    FOREIGN KEY (user_id) REFERENCES users(id)" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS decoy_answer_key (" +
            "    id      INTEGER PRIMARY KEY CHECK (id = 1)," +
            "    label   TEXT NOT NULL," +
            "    answers TEXT NOT NULL" +
            ");"
        );
        execute(
            "CREATE TABLE IF NOT EXISTS teacher_totp (" +
            "    teacher_id INTEGER PRIMARY KEY," +
            "    secret_enc BLOB NOT NULL," +
            "    FOREIGN KEY (teacher_id) REFERENCES users(id)" +
            ");"
        );
    }

    private static void migrateSchema() {
        safeAddColumn("users", "failed_attempts", "INTEGER NOT NULL DEFAULT 0");
        safeAddColumn("users", "locked_until", "INTEGER NOT NULL DEFAULT 0");
        safeAddColumn("users", "is_decoy", "INTEGER NOT NULL DEFAULT 0");
        safeAddColumn("quizzes", "is_decoy", "INTEGER NOT NULL DEFAULT 0");
        safeAddColumn("attempts", "anomaly_notes", "TEXT NOT NULL DEFAULT ''");
        safeAddColumn("quizzes", "owner_id", "INTEGER NOT NULL DEFAULT 0");
        safeAddColumn("quizzes", "time_limit_seconds", "INTEGER NOT NULL DEFAULT 120");
        safeAddColumn("quizzes", "opens_at", "INTEGER NOT NULL DEFAULT 0");
        safeAddColumn("quizzes", "closes_at", "INTEGER NOT NULL DEFAULT 0");
        safeAddColumn("attempts", "pending_marks", "INTEGER NOT NULL DEFAULT 0");
        safeAddColumn("attempts", "signature", "BLOB");
        safeAddColumn("attempts", "signer_type", "TEXT NOT NULL DEFAULT ''");
        safeAddColumn("attempts", "signer_id", "INTEGER NOT NULL DEFAULT 0");
        safeAddColumn("attempts", "audit_seq", "INTEGER NOT NULL DEFAULT 0");
        safeAddColumn("attempts", "chain_hmac", "BLOB");
        safeAddColumn("attempt_answers", "manual_score", "INTEGER NOT NULL DEFAULT -1");
        safeAddColumn("exam_sessions", "violations", "INTEGER NOT NULL DEFAULT 0");
        try {
            execute("CREATE UNIQUE INDEX IF NOT EXISTS ux_attempt_student_quiz ON attempts(student_id, quiz_id);");
        } catch (SQLException e) {
            System.err.println("[DB] Unique attempt index was not created: " + e.getMessage());
        }
    }

    private static void safeAddColumn(String table, String column, String definition) {
        try {
            execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition + ";");
        } catch (SQLException ignored) {
            // Column already exists.
        }
    }

    private static void execute(String sql) throws SQLException {
        try (Statement st = connection.createStatement()) {
            st.execute(sql);
        }
    }

    public static int lastInsertId() throws SQLException {
        try (Statement st = get().createStatement();
             ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    public static void beginTransaction() {
        try { get().setAutoCommit(false); }
        catch (SQLException e) { throw DatabaseException.safe("begin", e); }
    }

    public static void commit() {
        try {
            get().commit();
            get().setAutoCommit(true);
            AuditAnchor.syncFromDatabase();
        } catch (SQLException e) {
            throw DatabaseException.safe("commit", e);
        }
    }

    public static void rollback() {
        try {
            get().rollback();
            get().setAutoCommit(true);
        } catch (SQLException e) {
            throw DatabaseException.safe("rollback", e);
        }
    }

    /** Test helper. */
    public static String queryString(String sql, Object... args) {
        try (PreparedStatement ps = get().prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) bind(ps, i + 1, args[i]);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getString(1) != null ? rs.getString(1) : "";
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("query", e);
        }
    }

    public static int queryInt(String sql, Object... args) {
        try (PreparedStatement ps = get().prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) bind(ps, i + 1, args[i]);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw DatabaseException.safe("query", e);
        }
    }

    public static void exec(String sql, Object... args) {
        try (PreparedStatement ps = get().prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) bind(ps, i + 1, args[i]);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw DatabaseException.safe("exec", e);
        }
    }

    private static void bind(PreparedStatement ps, int i, Object arg) throws SQLException {
        if (arg == null) ps.setObject(i, null);
        else if (arg instanceof Integer n) ps.setInt(i, n);
        else if (arg instanceof Long n) ps.setLong(i, n);
        else if (arg instanceof byte[] b) ps.setBytes(i, b);
        else ps.setString(i, arg.toString());
    }
}
