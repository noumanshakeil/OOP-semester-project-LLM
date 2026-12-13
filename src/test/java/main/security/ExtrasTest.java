package main.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import main.db.DatabaseManager;
import main.exceptions.AuthenticationException;
import main.exceptions.TotpChallengeException;
import main.security.authz.Session;
import main.security.crypto.AppKeyStore;
import main.security.exam.ExamPaper;
import main.security.exam.ExamQuestion;
import main.service.AttemptService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExtrasTest {

    private SecuritySupport lab;

    @BeforeEach
    void setUp() throws Exception {
        lab = SecuritySupport.open();
    }

    @AfterEach
    void tearDown() {
        lab.close();
    }

    @Test
    void inviteIsRandomPerInstallAndRegenerationIsAudited() throws Exception {
        String first = AppKeyStore.currentInvite();
        assertTrue(first.matches("[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}"));
        SecuritySupport other = SecuritySupport.open();
        try {
            assertNotEquals(first, AppKeyStore.currentInvite());
        } finally {
            other.close();
            System.setProperty("quizsecurex.home", lab.home.toString());
            DatabaseManager.resetForTests();
            DatabaseManager.initialize();
        }
        Session teacher = lab.signupTeacher("lead");
        String next = lab.auth.regenerateInvite(teacher);
        assertNotEquals(first, next);
        assertEquals(next, AppKeyStore.currentInvite());
        assertThrows(main.exceptions.InvalidInputException.class,
            () -> lab.auth.signup("other.teacher", "Teacher#2026".toCharArray(), "TEACHER", first));
        assertTrue(DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM audit_log WHERE event_type = 'INVITE_REGENERATE'") >= 1);
        assertEquals(0, DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM audit_log WHERE details LIKE ?", "%" + next + "%"));
    }

    @Test
    void decoyLoginAndEditedAnswerKeyAreHighSeverity() {
        AuthenticationException ex = assertThrows(AuthenticationException.class,
            () -> lab.auth.login(Honeypot.DECOY_USERNAME, "Nope#12345".toCharArray()));
        assertEquals("Invalid username or password.", ex.getMessage());
        assertTrue(DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM audit_log WHERE event_type = 'HONEYTOKEN' AND details LIKE 'high;login%'") >= 1);

        DatabaseManager.exec("UPDATE decoy_answer_key SET answers = ? WHERE id = 1", "changed");
        Honeypot.check(null);
        assertTrue(DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM audit_log WHERE event_type = 'HONEYTOKEN' AND details LIKE 'high;decoy%'") >= 1);
        assertTrue(Honeypot.alertSummary().contains("honeytoken"));
    }

    @Test
    void fastAndIdenticalAnswersAreAdvisoryFlags() {
        lab.course();
        var quiz = lab.mcqQuiz();
        AttemptService attempts = new AttemptService();
        ExamPaper first = attempts.startExam(lab.student, quiz.getId());
        attempts.submit(lab.student, first.getToken(), choice(first, "signature"));
        String notes = DatabaseManager.queryString(
            "SELECT anomaly_notes FROM attempts WHERE student_id = ?", lab.student.userId());
        assertTrue(notes.contains("fast"));

        lab.auth.signup("s.two", "Student#2026".toCharArray(), "STUDENT", null);
        Session second = lab.auth.login("s.two", "Student#2026".toCharArray());
        lab.classes.enrollStudentByUsername(lab.teacher, lab.section, "s.two");
        ExamPaper again = attempts.startExam(second, quiz.getId());
        attempts.submit(second, again.getToken(), choice(again, "signature"));
        String secondNotes = DatabaseManager.queryString(
            "SELECT anomaly_notes FROM attempts WHERE student_id = ?", second.userId());
        assertTrue(secondNotes.contains("identical"));
        assertTrue(DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM audit_log WHERE event_type = 'ANSWER_ANOMALY'") >= 1);
    }

    @Test
    void totpMatchesRfc6238AndEnrolmentIsOptional() {
        byte[] secret = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
        assertEquals("287082", Totp.code(secret, 59_000L));
        assertEquals("081804", Totp.code(secret, 1_111_111_109_000L));
        assertTrue(Totp.verify(secret, "287082", 59_000L));
        assertFalse(Totp.verify(secret, "000000", 59_000L));

        Session teacher = lab.signupTeacher("otp.teacher");
        assertFalse(TotpStore.enabled(teacher.userId()));
        lab.auth.login("otp.teacher", "Teacher#2026".toCharArray());

        byte[] enrol = Totp.randomSecret();
        String nowCode = Totp.code(enrol, System.currentTimeMillis());
        lab.auth.enrolTotp(teacher, enrol, nowCode);
        assertTrue(TotpStore.enabled(teacher.userId()));
        assertThrows(TotpChallengeException.class,
            () -> lab.auth.login("otp.teacher", "Teacher#2026".toCharArray()));
        assertThrows(AuthenticationException.class,
            () -> lab.auth.login("otp.teacher", "Teacher#2026".toCharArray(),
                main.security.auth.KeystrokeSample.absent(), "000000"));
        String good = Totp.code(enrol, System.currentTimeMillis());
        Session back = lab.auth.login("otp.teacher", "Teacher#2026".toCharArray(),
            main.security.auth.KeystrokeSample.absent(), good);
        assertTrue(back.isTeacher());
        assertEquals(0, DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM audit_log WHERE event_type = 'TOTP_ENROL' AND details LIKE '%secret%'"));
    }

    private static Map<Integer, String> choice(ExamPaper paper, String answer) {
        Map<Integer, String> map = new HashMap<>();
        for (ExamQuestion q : paper.getQuestions()) {
            if (!q.isSubjective()) map.put(q.getId(), answer);
        }
        return map;
    }
}
