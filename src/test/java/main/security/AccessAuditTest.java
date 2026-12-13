package main.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import main.dao.ClassDAO;
import main.db.DatabaseManager;
import main.exceptions.AuthorizationException;
import main.exceptions.DatabaseException;
import main.exceptions.InvalidInputException;
import main.model.Quiz;
import main.model.SchoolClass;
import main.security.authz.Session;
import main.security.exam.ExamPaper;
import main.service.AttemptService;
import main.utils.SecurityUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AccessAuditTest {

    private SecuritySupport lab;
    private final AttemptService attempts = new AttemptService();

    @BeforeEach
    void setUp() throws Exception {
        lab = SecuritySupport.open();
        lab.course();
    }

    @AfterEach
    void tearDown() {
        lab.close();
    }

    @Test
    void movedStudentDoesNotExposeAnswersToTheNewTeacher() {
        Quiz quiz = lab.mcqQuiz();
        ExamPaper paper = attempts.startExam(lab.student, quiz.getId());
        int questionId = paper.getQuestions().get(0).getId();
        attempts.submit(lab.student, paper.getToken(), Map.of(questionId, "signature"));

        Session other = lab.signupTeacher("t.two");
        SchoolClass otherClass = lab.classes.createClass(other, "Section B");
        lab.classes.enrollStudentByUsername(other, otherClass, "s.one");

        var mine = attempts.attemptsForTeacher(lab.teacher);
        assertEquals(1, mine.size());
        assertEquals("signature", mine.get(0).getAnswers().get(questionId));
        assertTrue(attempts.attemptsForTeacher(other).isEmpty());
        assertTrue(attempts.pendingForTeacher(other).isEmpty());

        int attemptId = mine.get(0).getId();
        assertThrows(AuthorizationException.class, () -> attempts.awardedMarks(other, attemptId));
        Session stranger = lab.signupStudent("s.two");
        assertThrows(AuthorizationException.class, () -> attempts.awardedMarks(stranger, attemptId));
        assertThrows(AuthorizationException.class, () -> attempts.startExam(stranger, quiz.getId()));
    }

    @Test
    void unassignDoesNotClearADifferentClassAndReassignDropsTheOldLink() {
        Quiz quiz = lab.mcqQuiz();
        SchoolClass second = lab.classes.createClass(lab.teacher, "Section B");
        assertThrows(InvalidInputException.class,
            () -> lab.classes.unassignQuizFromClass(lab.teacher, second, quiz));
        assertEquals(lab.section.getId(), DatabaseManager.queryInt(
            "SELECT class_id FROM quizzes WHERE id = ?", quiz.getId()));
        assertEquals(1, DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM class_quizzes WHERE quiz_id = ?", quiz.getId()));

        lab.classes.assignQuizToClass(lab.teacher, second, quiz);
        assertEquals(second.getId(), DatabaseManager.queryInt(
            "SELECT class_id FROM quizzes WHERE id = ?", quiz.getId()));
        assertEquals(0, DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM class_quizzes WHERE class_id = ? AND quiz_id = ?",
            lab.section.getId(), quiz.getId()));
        assertEquals(1, DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM class_quizzes WHERE class_id = ? AND quiz_id = ?",
            second.getId(), quiz.getId()));
        assertTrue(lab.classes.getQuizzesForStudent(lab.student).isEmpty());
    }

    @Test
    void removingAStudentIsWrittenToTheAuditLog() {
        lab.classes.removeStudentFromClass(lab.teacher, lab.section, lab.student.userId());
        String details = DatabaseManager.queryString(
            "SELECT details FROM audit_log WHERE details LIKE 'remove %' ORDER BY seq DESC LIMIT 1");
        assertTrue(details.contains("class=" + lab.section.getId()));
        assertTrue(details.contains("student=" + lab.student.userId()));
    }

    @Test
    void classWriteFailureDoesNotLeakSql() {
        DatabaseException ex = assertThrows(DatabaseException.class,
            () -> new ClassDAO().enrollStudent(999_999, lab.student.userId()));
        String msg = ex.getMessage().toLowerCase();
        assertFalse(msg.contains("sqlite"));
        assertFalse(msg.contains("foreign"));
        assertFalse(msg.contains("constraint"));
    }

    @Test
    void aSecondLiveTokenCannotInsertAnotherAttempt() {
        Quiz quiz = lab.mcqQuiz();
        ExamPaper paper = attempts.startExam(lab.student, quiz.getId());
        byte[] extra = SecurityUtil.randomBytes(16);
        long now = System.currentTimeMillis();
        DatabaseManager.exec(
            "INSERT INTO exam_sessions (token, student_id, quiz_id, issued_at, expires_at, used, violations, seed, question_order, option_order) "
                + "VALUES (?, ?, ?, ?, ?, 0, 0, ?, ?, ?)",
            extra, lab.student.userId(), quiz.getId(), now, now + 120_000L, new byte[16], "", "");
        int questionId = paper.getQuestions().get(0).getId();
        attempts.submit(lab.student, paper.getToken(), Map.of(questionId, "signature"));
        InvalidInputException ex = assertThrows(InvalidInputException.class,
            () -> attempts.submit(lab.student, extra, Map.of(questionId, "paint")));
        assertTrue(ex.getMessage().toLowerCase().contains("already"));
        assertEquals(1, DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM attempts WHERE quiz_id = ?", quiz.getId()));
    }
}
