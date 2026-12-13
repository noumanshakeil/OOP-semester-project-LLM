package main.service;

import main.dao.ClassDAO;
import main.dao.QuizDAO;
import main.db.DatabaseManager;
import main.exceptions.InvalidInputException;
import main.exceptions.QuizNotFound;
import main.model.MCQQuestion;
import main.model.Question;
import main.model.Quiz;
import main.security.Honeypot;
import main.security.audit.AuditEventType;
import main.security.audit.AuditLog;
import main.security.authz.Authorizer;
import main.security.authz.Session;
import main.utils.Validator;
import java.util.ArrayList;
import java.util.List;

public class QuizService {

    private final QuizDAO quizDAO = new QuizDAO();
    private final ClassDAO classDAO = new ClassDAO();
    private final Authorizer authz = new Authorizer();
    private final AuditLog audit = new AuditLog();

    public void createQuiz(Session session, Quiz quiz) {
        authz.requireTeacher(session);
        if (quiz == null) throw new InvalidInputException("Quiz is required.");
        quiz.setTitle(Validator.title(quiz.getTitle(), "Quiz title", 120));
        if (quiz.getTimeLimitSeconds() <= 0) quiz.setTimeLimitSeconds(120);
        Validator.timeLimit(quiz.getTimeLimitSeconds());
        if (quiz.getQuestions().isEmpty() || quiz.getQuestions().size() > 50) {
            throw new InvalidInputException("A quiz needs between 1 and 50 questions.");
        }
        List<Question> clean = new ArrayList<>();
        for (Question q : quiz.getQuestions()) {
            if (q instanceof MCQQuestion mcq) {
                List<String> options = new ArrayList<>();
                for (String opt : mcq.getOptions()) options.add(Validator.optionText(opt));
                String correct = Validator.optionText(mcq.getCorrectAnswer());
                boolean found = false;
                for (String opt : options) if (opt.equalsIgnoreCase(correct)) found = true;
                if (!found) throw new InvalidInputException("The correct answer must match one of the options.");
                clean.add(new MCQQuestion(0, Validator.questionText(q.getQuestionText()),
                    Validator.marks(q.getMarks()), options, correct));
            } else {
                clean.add(new main.model.SubjectiveQuestion(0,
                    Validator.questionText(q.getQuestionText()), Validator.marks(q.getMarks())));
            }
        }
        quiz.getQuestions().clear();
        clean.forEach(quiz::addQuestion);
        quiz.setOwnerId(session.userId());
        if (quiz.getClassId() != 0) authz.requireOwnsClass(session, quiz.getClassId());

        DatabaseManager.tx(() -> {
            quizDAO.save(quiz);
            if (quiz.getClassId() != 0) classDAO.assignQuiz(quiz.getClassId(), quiz.getId());
            audit.append(AuditEventType.QUIZ_CREATE, session,
                "quiz=" + quiz.getId() + ";class=" + quiz.getClassId()
                    + ";limit=" + quiz.getTimeLimitSeconds());
        });
    }

    public List<Quiz> listOwned(Session session) {
        authz.requireTeacher(session);
        return quizDAO.listOwned(session.userId());
    }

    public List<Quiz> listForClass(Session session, int classId) {
        authz.requireOwnsClass(session, classId);
        return quizDAO.listForClass(classId);
    }

    public Quiz forTeacher(Session session, int quizId) {
        Honeypot.guardQuiz(session, quizId);
        authz.requireOwnsQuiz(session, quizId);
        Quiz quiz = quizDAO.loadForTeacher(quizId);
        if (quiz == null) throw new QuizNotFound("That quiz does not exist.");
        return quiz;
    }
}
