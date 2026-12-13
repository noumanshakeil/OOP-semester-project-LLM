package main.app;

import java.util.List;
import main.db.DatabaseManager;
import main.model.MCQQuestion;
import main.model.Quiz;
import main.model.SchoolClass;
import main.model.SubjectiveQuestion;
import main.security.authz.Session;
import main.security.crypto.AppKeyStore;
import main.service.AuthService;
import main.service.ClassService;
import main.service.QuizService;

/**
 * Builds a fake class the first time the database is empty.
 * Credentials are obvious placeholders, documented in the README.
 */
public final class DemoSeeder {

    public static final String TEACHER = "demo.teacher";
    public static final String TEACHER_PASSWORD = "Teacher#2026";
    public static final String STUDENT = "demo.student";
    public static final String STUDENT_PASSWORD = "Student#2026";
    public static final String INVITE = AppKeyStore.DEFAULT_INVITE;

    private DemoSeeder() {}

    public static void seedIfEmpty() {
        if (DatabaseManager.queryInt("SELECT COUNT(*) FROM users") > 0) return;

        AuthService auth = new AuthService();
        auth.signup(TEACHER, TEACHER_PASSWORD.toCharArray(), "TEACHER", INVITE);
        auth.signup(STUDENT, STUDENT_PASSWORD.toCharArray(), "STUDENT", null);

        Session teacher = auth.login(TEACHER, TEACHER_PASSWORD.toCharArray());
        ClassService classes = new ClassService();
        SchoolClass section = classes.createClass(teacher, "CS-353 Demo Section");
        classes.enrollStudentByUsername(teacher, section, STUDENT);

        Quiz quiz = new Quiz(0, "Information Security Basics", section.getId());
        quiz.setTimeLimitSeconds(180);
        quiz.addQuestion(new MCQQuestion(0,
            "Which control shows that a saved score was not edited afterwards?",
            5,
            List.of("A longer password", "A digital signature", "Fullscreen mode", "A painted lock icon"),
            "A digital signature"));
        quiz.addQuestion(new MCQQuestion(0,
            "Where is the audit HMAC key kept?",
            5,
            List.of("In the quiz table", "In the attempt row", "In the keystore outside the database", "Next to the password hash"),
            "In the keystore outside the database"));
        quiz.addQuestion(new SubjectiveQuestion(0,
            "Name one thing this application does not claim to stop.",
            10));
        new QuizService().createQuiz(teacher, quiz);
        teacher.clearSecrets();
        System.out.println("[SEED] Demo class ready. Teacher " + TEACHER + " / student " + STUDENT);
    }
}
