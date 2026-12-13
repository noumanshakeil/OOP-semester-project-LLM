package main.security;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import main.db.DatabaseManager;
import main.model.MCQQuestion;
import main.model.Question;
import main.model.Quiz;
import main.model.SchoolClass;
import main.model.SubjectiveQuestion;
import main.security.authz.Session;
import main.security.crypto.AppKeyStore;
import main.service.AuthService;
import main.service.ClassService;
import main.service.QuizService;

/** Fresh app-data directory and a small enrolled course for integration tests. */
public final class SecuritySupport {

    public final Path home;
    public final AuthService auth = new AuthService();
    public final ClassService classes = new ClassService();
    public final QuizService quizzes = new QuizService();
    public Session teacher;
    public Session student;
    public SchoolClass section;

    private SecuritySupport(Path home) {
        this.home = home;
    }

    public static SecuritySupport open() throws Exception {
        Path home = Files.createTempDirectory("qsx-test");
        System.setProperty("quizsecurex.home", home.toString());
        DatabaseManager.resetForTests();
        DatabaseManager.initialize();
        return new SecuritySupport(home);
    }

    public void close() {
        DatabaseManager.close();
        AppKeyStore.reset();
    }

    public Session signupTeacher(String name) {
        auth.signup(name, "Teacher#2026".toCharArray(), "TEACHER", AppKeyStore.currentInvite());
        return auth.login(name, "Teacher#2026".toCharArray());
    }

    public Session signupStudent(String name) {
        auth.signup(name, "Student#2026".toCharArray(), "STUDENT", null);
        return auth.login(name, "Student#2026".toCharArray());
    }

    public void course() {
        teacher = signupTeacher("t.one");
        student = signupStudent("s.one");
        section = classes.createClass(teacher, "Section A");
        classes.enrollStudentByUsername(teacher, section, "s.one");
    }

    public Quiz mcqQuiz() {
        Quiz quiz = new Quiz(0, "Integrity quiz", section.getId());
        quiz.setTimeLimitSeconds(120);
        quiz.addQuestion(new MCQQuestion(0, "Pick the signature", 5,
            List.of("paint", "signature", "timer", "clipboard"), "signature"));
        quizzes.createQuiz(teacher, quiz);
        return quiz;
    }

    public Quiz mixedQuiz() {
        Quiz quiz = new Quiz(0, "Mixed quiz", section.getId());
        quiz.setTimeLimitSeconds(120);
        quiz.addQuestion(new MCQQuestion(0, "First", 5,
            List.of("yes", "no", "maybe", "later"), "yes"));
        quiz.addQuestion(new SubjectiveQuestion(0, "Explain a control.", 10));
        quizzes.createQuiz(teacher, quiz);
        return quiz;
    }

    public static int questionId(Quiz quiz, Class<? extends Question> type) {
        for (Question q : quiz.getQuestions()) {
            if (type.isInstance(q)) return q.getId();
        }
        throw new IllegalStateException("question not found");
    }
}
