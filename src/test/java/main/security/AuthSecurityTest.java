package main.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import main.db.DatabaseManager;
import main.exceptions.AuthenticationException;
import main.exceptions.AuthorizationException;
import main.exceptions.InvalidInputException;
import main.security.authz.Session;
import main.security.crypto.AppKeyStore;
import main.service.AttemptService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AuthSecurityTest {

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
    void unknownUserAndWrongPasswordShareOneMessage() {
        lab.signupStudent("ada");
        AuthenticationException missing = assertThrows(AuthenticationException.class,
            () -> lab.auth.login("nobody", "Student#2026".toCharArray()));
        AuthenticationException wrong = assertThrows(AuthenticationException.class,
            () -> lab.auth.login("ada", "Student#9999".toCharArray()));
        assertEquals("Invalid username or password.", missing.getMessage());
        assertEquals(missing.getMessage(), wrong.getMessage());
    }

    @Test
    void plaintextLegacyRowDoesNotCrashOrMatch() {
        DatabaseManager.exec(
            "INSERT INTO users (username, password, role) VALUES (?, ?, ?)",
            "legacy", "secret", "STUDENT");
        AuthenticationException ex = assertThrows(AuthenticationException.class,
            () -> lab.auth.login("legacy", "secret".toCharArray()));
        assertEquals("Invalid username or password.", ex.getMessage());
    }

    @Test
    void fiveFailuresLockTheAccount() {
        lab.signupStudent("ada");
        for (int i = 0; i < 4; i++) {
            AuthenticationException ex = assertThrows(AuthenticationException.class,
                () -> lab.auth.login("ada", "Wrong#1234".toCharArray()));
            assertEquals("Invalid username or password.", ex.getMessage());
        }
        AuthenticationException fifth = assertThrows(AuthenticationException.class,
            () -> lab.auth.login("ada", "Wrong#1234".toCharArray()));
        assertTrue(fifth.getMessage().toLowerCase().contains("locked"));

        AuthenticationException still = assertThrows(AuthenticationException.class,
            () -> lab.auth.login("ada", "Student#2026".toCharArray()));
        assertTrue(still.getMessage().toLowerCase().contains("locked"));
        int locked = DatabaseManager.queryInt(
            "SELECT CASE WHEN locked_until > ? THEN 1 ELSE 0 END FROM users WHERE username = 'ada'",
            System.currentTimeMillis());
        assertEquals(1, locked);
    }

    @Test
    void teacherSignupRequiresInviteAndStudentCannotSelfAssign() {
        assertThrows(InvalidInputException.class,
            () -> lab.auth.signup("teach", "Teacher#2026".toCharArray(), "TEACHER", "nope"));
        assertThrows(InvalidInputException.class,
            () -> lab.auth.signup("teach", "Teacher#2026".toCharArray(), "TEACHER", null));
        Session teacher = lab.signupTeacher("teach");
        assertTrue(teacher.isTeacher());
        assertEquals(0, DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM users WHERE username = 'teach' AND password NOT LIKE '$2%'"));
    }

    @Test
    void studentCannotCallTeacherActions() {
        lab.course();
        var quiz = lab.mcqQuiz();
        AuthorizationException denied = assertThrows(AuthorizationException.class,
            () -> lab.classes.createClass(lab.student, "Stolen class"));
        assertEquals("Access denied.", denied.getMessage());
        assertThrows(AuthorizationException.class,
            () -> lab.quizzes.createQuiz(lab.student, quiz));
        assertThrows(AuthorizationException.class,
            () -> new AttemptService().awardSubjectiveMarks(lab.student, 1, 1, 1));
    }

    @Test
    void unassignedQuizIsNotPublic() {
        lab.course();
        var quiz = new main.model.Quiz(0, "Unassigned", 0);
        quiz.setTimeLimitSeconds(60);
        quiz.addQuestion(new main.model.MCQQuestion(0, "Q", 5,
            java.util.List.of("a", "b", "c", "d"), "a"));
        lab.quizzes.createQuiz(lab.teacher, quiz);
        assertFalse(new main.dao.AccessDAO().hasAccess(quiz.getId(), lab.student.userId()));
        assertThrows(AuthorizationException.class,
            () -> new AttemptService().startExam(lab.student, quiz.getId()));
    }

    @Test
    void passwordChangeRekeysTeacherLogin() {
        Session teacher = lab.signupTeacher("teach");
        lab.auth.changePassword(teacher, "Teacher#2026".toCharArray(), "Changed#2026".toCharArray());
        assertThrows(AuthenticationException.class,
            () -> lab.auth.login("teach", "Teacher#2026".toCharArray()));
        Session again = lab.auth.login("teach", "Changed#2026".toCharArray());
        assertTrue(again.isTeacher());
        assertTrue(again.teacherPrivate() != null);
    }

    @Test
    void weakPasswordRejected() {
        assertThrows(InvalidInputException.class,
            () -> lab.auth.signup("ada", "short".toCharArray(), "STUDENT", null));
    }
}
