package main.service;

import main.dao.ClassDAO;
import main.dao.QuizDAO;
import main.dao.UserDAO;
import main.db.DatabaseManager;
import main.exceptions.InvalidInputException;
import main.model.Quiz;
import main.model.SchoolClass;
import main.model.Student;
import main.model.User;
import main.security.audit.AuditEventType;
import main.security.audit.AuditLog;
import main.security.authz.Authorizer;
import main.security.authz.Session;
import main.utils.Validator;
import java.util.ArrayList;
import java.util.List;

public class ClassService {

    private final ClassDAO classDAO = new ClassDAO();
    private final QuizDAO quizDAO = new QuizDAO();
    private final UserDAO userDAO = new UserDAO();
    private final Authorizer authz = new Authorizer();
    private final AuditLog audit = new AuditLog();

    public SchoolClass createClass(Session session, String name) {
        authz.requireTeacher(session);
        String clean = Validator.className(name);
        SchoolClass sc = new SchoolClass(0, clean, session.userId());
        DatabaseManager.tx(() -> {
            classDAO.save(sc);
            audit.append(AuditEventType.QUIZ_EDIT, session, "create-class id=" + sc.getId());
        });
        return sc;
    }

    public List<SchoolClass> getClassesForTeacher(Session session) {
        authz.requireTeacher(session);
        return classDAO.findByTeacherId(session.userId());
    }

    public SchoolClass findOwned(Session session, int classId) {
        authz.requireOwnsClass(session, classId);
        return classDAO.findById(classId);
    }

    public void enrollStudentByUsername(Session session, SchoolClass sc, String username) {
        authz.requireOwnsClass(session, sc.getId());
        Validator.username(username);
        User user = userDAO.findByUsername(username);
        if (user == null || !(user instanceof Student)) {
            throw new InvalidInputException("No student has that username.");
        }
        int studentId = user.getId();
        DatabaseManager.tx(() -> {
            classDAO.removeStudentFromAll(studentId);
            classDAO.enrollStudent(sc.getId(), studentId);
            audit.append(AuditEventType.QUIZ_EDIT, session,
                "enrol class=" + sc.getId() + ";student=" + studentId);
        });
    }

    public void removeStudentFromClass(Session session, SchoolClass sc, int studentId) {
        authz.requireOwnsClass(session, sc.getId());
        DatabaseManager.tx(() -> {
            classDAO.removeStudent(sc.getId(), studentId);
            audit.append(AuditEventType.QUIZ_EDIT, session,
                "remove class=" + sc.getId() + ";student=" + studentId);
        });
    }

    public List<Student> getStudentsInClass(Session session, SchoolClass sc) {
        authz.requireOwnsClass(session, sc.getId());
        SchoolClass fresh = classDAO.findById(sc.getId());
        List<Student> result = new ArrayList<>();
        if (fresh == null) return result;
        for (int sid : fresh.getStudentIds()) {
            User u = userDAO.findById(sid);
            if (u instanceof Student s) result.add(s);
        }
        return result;
    }

    public void assignQuizToClass(Session session, SchoolClass sc, Quiz quiz) {
        authz.requireOwnsClass(session, sc.getId());
        authz.requireOwnsQuiz(session, quiz.getId());
        DatabaseManager.tx(() -> {
            Quiz current = quizDAO.findHeader(quiz.getId());
            if (current == null) throw new InvalidInputException("That quiz does not exist.");
            int previous = current.getClassId();
            if (previous != 0 && previous != sc.getId()) {
                classDAO.unassignQuiz(previous, quiz.getId());
            }
            quizDAO.updateClassId(quiz.getId(), sc.getId());
            classDAO.assignQuiz(sc.getId(), quiz.getId());
            audit.append(AuditEventType.QUIZ_EDIT, session,
                "assign quiz=" + quiz.getId() + ";class=" + sc.getId());
        });
        quiz.setClassId(sc.getId());
    }

    public void unassignQuizFromClass(Session session, SchoolClass sc, Quiz quiz) {
        authz.requireOwnsClass(session, sc.getId());
        authz.requireOwnsQuiz(session, quiz.getId());
        Quiz current = quizDAO.findHeader(quiz.getId());
        if (current == null || current.getClassId() != sc.getId()) {
            throw new InvalidInputException("That quiz is not assigned to this class.");
        }
        DatabaseManager.tx(() -> {
            quizDAO.updateClassId(quiz.getId(), 0);
            classDAO.unassignQuiz(sc.getId(), quiz.getId());
            audit.append(AuditEventType.QUIZ_EDIT, session,
                "unassign quiz=" + quiz.getId() + ";class=" + sc.getId());
        });
        quiz.setClassId(0);
    }

    public List<Quiz> getQuizzesForClass(Session session, SchoolClass sc) {
        authz.requireOwnsClass(session, sc.getId());
        return quizDAO.listForClass(sc.getId());
    }

    /** Enrolled class quizzes only. Unassigned quizzes are not visible. */
    public List<Quiz> getQuizzesForStudent(Session session) {
        authz.requireStudent(session);
        return quizDAO.listForStudent(session.userId());
    }

    public SchoolClass getClassForStudent(Session session) {
        authz.requireStudent(session);
        return classDAO.findByStudentId(session.userId());
    }

    public List<Quiz> listOwned(Session session) {
        authz.requireTeacher(session);
        return quizDAO.listOwned(session.userId());
    }
}
