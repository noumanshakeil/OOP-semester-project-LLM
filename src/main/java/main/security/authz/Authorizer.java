package main.security.authz;

import main.dao.AccessDAO;
import main.dao.AttemptDAO;
import main.dao.ClassDAO;
import main.dao.QuizDAO;
import main.db.DatabaseManager;
import main.exceptions.AuthorizationException;
import main.model.Quiz;
import main.model.SchoolClass;
import main.security.audit.AuditEventType;
import main.security.audit.AuditLog;

/**
 * The only access-control decision point. Service methods call this
 * before they touch a quiz, class, attempt, or mark.
 */
public final class Authorizer {

    private final ClassDAO classes = new ClassDAO();
    private final QuizDAO quizzes = new QuizDAO();
    private final AttemptDAO attempts = new AttemptDAO();
    private final AccessDAO access = new AccessDAO();
    private final AuditLog audit = new AuditLog();

    public void requireTeacher(Session session) {
        requireLogin(session);
        if (!session.isTeacher()) deny(session, "teacher role required");
    }

    public void requireStudent(Session session) {
        requireLogin(session);
        if (!session.isStudent()) deny(session, "student role required");
    }

    public void requireSelf(Session session, int userId) {
        requireLogin(session);
        if (session.userId() != userId) deny(session, "user " + userId);
    }

    public void requireOwnsClass(Session session, int classId) {
        requireTeacher(session);
        SchoolClass sc = classes.findById(classId);
        if (sc == null || sc.getTeacherId() != session.userId()) {
            deny(session, "class " + classId);
        }
    }

    public void requireOwnsQuiz(Session session, int quizId) {
        requireTeacher(session);
        Quiz quiz = quizzes.findHeader(quizId);
        if (quiz == null) deny(session, "quiz " + quizId);
        if (quiz.getOwnerId() == session.userId()) return;
        if (quiz.getClassId() != 0) {
            SchoolClass sc = classes.findById(quiz.getClassId());
            if (sc != null && sc.getTeacherId() == session.userId()) return;
        }
        deny(session, "quiz " + quizId);
    }

    public void requireCanAttempt(Session session, int quizId) {
        requireStudent(session);
        if (!access.hasAccess(quizId, session.userId())) {
            deny(session, "attempt quiz " + quizId);
        }
    }

    public void requireCanGrade(Session session, int attemptId) {
        requireTeacher(session);
        AttemptDAO.Header header = attempts.header(attemptId);
        if (header == null) deny(session, "attempt " + attemptId);
        requireOwnsQuiz(session, header.quizId);
    }

    public void requireCanReadAttempt(Session session, int attemptId) {
        requireLogin(session);
        AttemptDAO.Header header = attempts.header(attemptId);
        if (header == null) deny(session, "attempt " + attemptId);
        if (session.isStudent()) {
            if (header.studentId != session.userId()) deny(session, "attempt " + attemptId);
            return;
        }
        requireOwnsQuiz(session, header.quizId);
    }

    private void requireLogin(Session session) {
        if (session == null) deny(null, "no session");
    }

    private void deny(Session session, String why) {
        try {
            if (DatabaseManager.get().getAutoCommit()) {
                DatabaseManager.tx(() -> audit.append(AuditEventType.ACCESS_DENIED, session, why));
            }
        } catch (RuntimeException | java.sql.SQLException ignored) {
            // The denial still stands if the audit write fails.
        }
        throw new AuthorizationException("Access denied.");
    }
}
