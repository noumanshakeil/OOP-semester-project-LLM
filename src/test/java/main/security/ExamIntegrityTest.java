package main.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import main.db.DatabaseManager;
import main.exceptions.AuthorizationException;
import main.exceptions.IntegrityException;
import main.exceptions.InvalidInputException;
import main.model.MCQQuestion;
import main.model.Quiz;
import main.security.authz.Session;
import main.security.crypto.ResultSigner;
import main.security.exam.ExamPaper;
import main.security.exam.ExamQuestion;
import main.security.exam.Receipt;
import main.service.AttemptService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExamIntegrityTest {

    private SecuritySupport lab;
    private AttemptService attempts;

    @BeforeEach
    void setUp() throws Exception {
        lab = SecuritySupport.open();
        lab.course();
        attempts = new AttemptService();
    }

    @AfterEach
    void tearDown() {
        lab.close();
    }

    @Test
    void editingAScoreBreaksTheSignatureAndCountersignRefusesIt() {
        Quiz quiz = lab.mcqQuiz();
        Receipt receipt = submitCorrect(quiz);
        ResultSigner signer = new ResultSigner();
        assertTrue(signer.verify(receipt.attemptId).valid);

        DatabaseManager.exec("UPDATE attempts SET score = 0 WHERE id = ?", receipt.attemptId);
        assertFalse(signer.verify(receipt.attemptId).valid, "tampered score must not verify");

        lab.auth.login("t.one", "Teacher#2026".toCharArray());
        assertFalse(signer.verify(receipt.attemptId).valid,
            "a teacher unlock must not re-sign a row that already fails");
    }

    @Test
    void tokenCannotBeReusedOrUsedAfterExpiry() {
        Quiz quiz = lab.mcqQuiz();
        ExamPaper paper = attempts.startExam(lab.student, quiz.getId());
        Receipt receipt = attempts.submit(lab.student, paper.getToken(), answers(paper, "signature"));
        assertEquals(5, receipt.score);

        InvalidInputException reuse = assertThrows(InvalidInputException.class,
            () -> attempts.submit(lab.student, paper.getToken(), answers(paper, "signature")));
        assertTrue(reuse.getMessage().toLowerCase().contains("expired")
            || reuse.getMessage().toLowerCase().contains("already"));

        Quiz second = lab.mcqQuiz();
        // Same title is allowed; this is a second quiz id.
        ExamPaper again = attempts.startExam(lab.student, second.getId());
        DatabaseManager.exec("UPDATE exam_sessions SET expires_at = 1 WHERE quiz_id = ?", second.getId());
        assertThrows(InvalidInputException.class,
            () -> attempts.submit(lab.student, again.getToken(), answers(again, "signature")));
    }

    @Test
    void secondStartAfterSubmitIsRejected() {
        Quiz quiz = lab.mcqQuiz();
        submitCorrect(quiz);
        assertThrows(InvalidInputException.class, () -> attempts.startExam(lab.student, quiz.getId()));
        assertEquals(1, DatabaseManager.queryInt(
            "SELECT COUNT(*) FROM attempts WHERE student_id = ? AND quiz_id = ?",
            lab.student.userId(), quiz.getId()));
    }

    @Test
    void awardIsBoundedIdempotentAndOwned() {
        Quiz quiz = lab.mixedQuiz();
        ExamPaper paper = attempts.startExam(lab.student, quiz.getId());
        Map<Integer, String> answers = new HashMap<>();
        int subjectiveId = 0;
        for (ExamQuestion q : paper.getQuestions()) {
            if (q.isSubjective()) {
                subjectiveId = q.getId();
                answers.put(q.getId(), "A control is a signature.");
            } else {
                answers.put(q.getId(), "yes");
            }
        }
        Receipt receipt = attempts.submit(lab.student, paper.getToken(), answers);
        int qid = subjectiveId;

        attempts.awardSubjectiveMarks(lab.teacher, receipt.attemptId, qid, 4);
        assertEquals(9, DatabaseManager.queryInt("SELECT score FROM attempts WHERE id = ?", receipt.attemptId));

        assertThrows(InvalidInputException.class,
            () -> attempts.awardSubjectiveMarks(lab.teacher, receipt.attemptId, qid, 4));
        assertEquals(9, DatabaseManager.queryInt("SELECT score FROM attempts WHERE id = ?", receipt.attemptId));

        assertThrows(InvalidInputException.class,
            () -> attempts.awardSubjectiveMarks(lab.teacher, receipt.attemptId, qid, 50));

        Session other = lab.signupTeacher("t.two");
        assertThrows(AuthorizationException.class,
            () -> attempts.awardSubjectiveMarks(other, receipt.attemptId, qid, 1));
    }

    @Test
    void swappedQuestionCiphertextFailsAuthentication() {
        Quiz quiz = new Quiz(0, "Two stems", lab.section.getId());
        quiz.setTimeLimitSeconds(60);
        quiz.addQuestion(new MCQQuestion(0, "Alpha stem", 5, java.util.List.of("a", "b", "c", "d"), "a"));
        quiz.addQuestion(new MCQQuestion(0, "Beta stem", 5, java.util.List.of("a", "b", "c", "d"), "b"));
        lab.quizzes.createQuiz(lab.teacher, quiz);

        int first = DatabaseManager.queryInt(
            "SELECT id FROM questions WHERE quiz_id = ? ORDER BY position LIMIT 1", quiz.getId());
        int second = DatabaseManager.queryInt(
            "SELECT id FROM questions WHERE quiz_id = ? ORDER BY position DESC LIMIT 1", quiz.getId());
        String a = text(first);
        String b = text(second);
        DatabaseManager.exec("UPDATE questions SET question_text = ? WHERE id = ?", b, first);
        DatabaseManager.exec("UPDATE questions SET question_text = ? WHERE id = ?", a, second);

        assertThrows(IntegrityException.class, () -> lab.quizzes.forTeacher(lab.teacher, quiz.getId()));
    }

    @Test
    void closedWindowIsRejected() {
        Quiz quiz = lab.mcqQuiz();
        DatabaseManager.exec("UPDATE quizzes SET closes_at = 1 WHERE id = ?", quiz.getId());
        InvalidInputException ex = assertThrows(InvalidInputException.class,
            () -> attempts.startExam(lab.student, quiz.getId()));
        assertTrue(ex.getMessage().toLowerCase().contains("closed"));
    }

    @Test
    void violationsCapAtThree() {
        Quiz quiz = lab.mcqQuiz();
        ExamPaper paper = attempts.startExam(lab.student, quiz.getId());
        assertEquals(1, attempts.recordViolation(lab.student, paper.getToken()));
        assertEquals(2, attempts.recordViolation(lab.student, paper.getToken()));
        assertEquals(3, attempts.recordViolation(lab.student, paper.getToken()));
        assertEquals(3, attempts.recordViolation(lab.student, paper.getToken()));
    }

    private Receipt submitCorrect(Quiz quiz) {
        ExamPaper paper = attempts.startExam(lab.student, quiz.getId());
        return attempts.submit(lab.student, paper.getToken(), answers(paper, "signature"));
    }

    private static Map<Integer, String> answers(ExamPaper paper, String choice) {
        Map<Integer, String> map = new HashMap<>();
        for (ExamQuestion q : paper.getQuestions()) {
            if (!q.isSubjective()) map.put(q.getId(), choice);
        }
        return map;
    }

    private static String text(int questionId) {
        try (var ps = DatabaseManager.get().prepareStatement(
                "SELECT question_text FROM questions WHERE id = ?")) {
            ps.setInt(1, questionId);
            try (var rs = ps.executeQuery()) {
                rs.next();
                return rs.getString(1);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
