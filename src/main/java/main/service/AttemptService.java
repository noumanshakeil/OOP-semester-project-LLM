package main.service;

import main.dao.AttemptDAO;
import main.dao.ExamSessionDAO;
import main.dao.QuizDAO;
import main.db.DatabaseManager;
import main.exceptions.AuthorizationException;
import main.exceptions.IntegrityException;
import main.exceptions.InvalidInputException;
import main.exceptions.QuizNotFound;
import main.model.AttemptRecord;
import main.model.MCQQuestion;
import main.model.Question;
import main.model.Quiz;
import main.model.SubjectiveQuestion;
import main.security.Honeypot;
import main.security.audit.AuditEventType;
import main.security.audit.AuditLog;
import main.security.authz.Authorizer;
import main.security.authz.Session;
import main.security.crypto.ResultSigner;
import main.security.exam.AttemptCheck;
import main.security.exam.ExamPaper;
import main.security.exam.ExamQuestion;
import main.security.exam.Receipt;
import main.utils.SecurityUtil;
import main.utils.TimerUtil;
import main.utils.Validator;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Scoring, exam tokens, and marking. The student UI never receives
 * correct answers and never writes a score of its own.
 */
public class AttemptService {

    private final QuizDAO quizzes = new QuizDAO();
    private final AttemptDAO attempts = new AttemptDAO();
    private final ExamSessionDAO sessions = new ExamSessionDAO();
    private final Authorizer authz = new Authorizer();
    private final AuditLog audit = new AuditLog();
    private final ResultSigner signer = new ResultSigner();

    public ExamPaper startExam(Session session, int quizId) {
        Honeypot.guardQuiz(session, quizId);
        authz.requireCanAttempt(session, quizId);
        if (attempts.hasAttempted(session.userId(), quizId)) {
            throw new InvalidInputException("You have already completed this quiz.");
        }
        Quiz quiz = quizzes.loadForStudent(quizId);
        if (quiz == null) throw new QuizNotFound("That quiz does not exist.");
        long now = System.currentTimeMillis();
        if (quiz.getOpensAt() > 0 && now < quiz.getOpensAt()) {
            throw new InvalidInputException("This quiz is not open yet.");
        }
        if (quiz.getClosesAt() > 0 && now > quiz.getClosesAt()) {
            throw new InvalidInputException("This quiz is closed.");
        }
        int limit = quiz.getTimeLimitSeconds() > 0 ? quiz.getTimeLimitSeconds() : 120;
        byte[] token = SecurityUtil.randomBytes(16);
        byte[] seed = SecurityUtil.randomBytes(16);
        List<Question> order = new ArrayList<>(quiz.getQuestions());
        Collections.shuffle(order, new Random(ByteBuffer.wrap(seed).getLong()));

        List<ExamQuestion> paper = new ArrayList<>();
        StringBuilder qOrder = new StringBuilder();
        StringBuilder optOrder = new StringBuilder();
        for (Question q : order) {
            if (qOrder.length() > 0) qOrder.append(',');
            qOrder.append(q.getId());
            List<String> options = List.of();
            if (q instanceof MCQQuestion mcq) {
                List<String> shuffled = new ArrayList<>(mcq.getOptions());
                Collections.shuffle(shuffled, new Random(ByteBuffer.wrap(seed).getLong() ^ q.getId()));
                options = shuffled;
                if (optOrder.length() > 0) optOrder.append(';');
                optOrder.append(q.getId());
                for (String opt : shuffled) {
                    int idx = mcq.getOptions().indexOf(opt);
                    optOrder.append(',').append(idx);
                }
            }
            paper.add(new ExamQuestion(q.getId(), q.getQuestionText(), q.getMarks(),
                q instanceof SubjectiveQuestion, options));
        }
        String questions = qOrder.toString();
        String options = optOrder.toString();
        long expiry = TimerUtil.expiryMillis(now, limit);
        DatabaseManager.tx(() -> {
            sessions.revokeOpen(session.userId(), quizId);
            sessions.insert(token, session.userId(), quizId, now, expiry, seed, questions, options);
            audit.append(AuditEventType.QUIZ_START, session,
                "quiz=" + quizId + ";token=" + SecurityUtil.fingerprint(SecurityUtil.sha256(token)));
        });
        return new ExamPaper(quizId, quiz.getTitle(), limit, expiry, token, paper);
    }

    public int recordViolation(Session session, byte[] token) {
        authz.requireStudent(session);
        int count = sessions.bumpViolation(token, session.userId(), System.currentTimeMillis());
        if (count < 0) throw new InvalidInputException("This exam session is no longer active.");
        DatabaseManager.tx(() -> audit.append(AuditEventType.VIOLATION, session,
            "count=" + count + ";token=" + SecurityUtil.fingerprint(SecurityUtil.sha256(token))));
        return count;
    }

    public Receipt submit(Session session, byte[] token, Map<Integer, String> rawAnswers) {
        authz.requireStudent(session);
        ExamSessionDAO.Row row = sessions.find(token);
        if (row == null || row.studentId != session.userId()) {
            DatabaseManager.tx(() -> audit.append(AuditEventType.ACCESS_DENIED, session, "submit token"));
            throw new AuthorizationException("Access denied.");
        }
        if (attempts.hasAttempted(session.userId(), row.quizId)) {
            throw new InvalidInputException("You have already completed this quiz.");
        }
        Quiz quiz = quizzes.loadForTeacher(row.quizId);
        if (quiz == null) throw new QuizNotFound("That quiz does not exist.");

        Map<Integer, String> answers = new LinkedHashMap<>();
        if (rawAnswers != null) {
            for (Map.Entry<Integer, String> e : rawAnswers.entrySet()) {
                answers.put(e.getKey(), Validator.answer(e.getValue()));
            }
        }

        int score = 0;
        int pending = 0;
        int total = 0;
        List<AttemptDAO.GradedAnswer> graded = new ArrayList<>();
        for (Question q : quiz.getQuestions()) {
            total += q.getMarks();
            String ans = answers.getOrDefault(q.getId(), "");
            if (q instanceof SubjectiveQuestion) {
                graded.add(new AttemptDAO.GradedAnswer(q.getId(), ans, -1));
                pending += q.getMarks();
            } else {
                int marks = q.evaluate(ans);
                graded.add(new AttemptDAO.GradedAnswer(q.getId(), ans, marks));
                score += marks;
            }
        }
        int violations = Math.min(3, Math.max(0, row.violations));
        long now = System.currentTimeMillis();
        int finalScore = score;
        int finalPending = pending;
        int finalTotal = total;
        int[] idBox = new int[1];
        AuditLog.Entry[] entryBox = new AuditLog.Entry[1];

        DatabaseManager.tx(() -> {
            int consumed = sessions.consume(token, session.userId(), now);
            if (consumed != 1) {
                throw new InvalidInputException("This exam session is expired or already submitted.");
            }
            int id = attempts.insert(session.userId(), row.quizId, finalScore, finalTotal,
                finalPending, violations, now);
            attempts.insertAnswers(id, graded);
            entryBox[0] = audit.append(AuditEventType.QUIZ_SUBMIT, session,
                "attempt=" + id + ";quiz=" + row.quizId + ";score=" + finalScore
                    + ";violations=" + violations);
            signer.signSystem(id, entryBox[0].seq, entryBox[0].hmac);
            String notes = anomalyNotes(id, session.userId(), row.quizId, row.issuedAt, now, graded);
            if (!notes.isEmpty()) {
                attempts.setAnomaly(id, notes);
                audit.append(AuditEventType.ANSWER_ANOMALY, session, "attempt=" + id + ";" + notes);
            }
            idBox[0] = id;
        });

        return new Receipt(idBox[0], finalScore, finalTotal, finalPending, violations,
            SecurityUtil.fingerprint(attempts.header(idBox[0]).signature),
            SecurityUtil.fingerprint(entryBox[0].hmac));
    }

    public void awardSubjectiveMarks(Session session, int attemptId, int questionId, int marks) {
        authz.requireCanGrade(session, attemptId);
        AttemptCheck before = signer.verify(attemptId);
        if (!before.valid) {
            throw new IntegrityException("This result failed verification and was not re-graded.");
        }
        Validator.awarded(marks, attemptsQuestionMax(questionId));
        DatabaseManager.tx(() -> {
            attempts.awardPending(attemptId, questionId, marks);
            AuditLog.Entry entry = audit.append(AuditEventType.GRADING, session,
                "attempt=" + attemptId + ";question=" + questionId + ";marks=" + marks);
            AttemptDAO.Header header = attempts.header(attemptId);
            if (header.pending == 0) {
                signer.signTeacher(session, attemptId, entry.seq, entry.hmac);
            } else {
                signer.signSystem(attemptId, entry.seq, entry.hmac);
            }
        });
    }

    private String anomalyNotes(int attemptId, int studentId, int quizId, long issuedAt, long submittedAt,
                                List<AttemptDAO.GradedAnswer> mine) {
        StringBuilder notes = new StringBuilder();
        int mcq = 0;
        for (AttemptDAO.GradedAnswer a : mine) if (a.manualScore >= 0) mcq++;
        long elapsed = submittedAt - issuedAt;
        if (mcq > 0 && elapsed >= 0 && elapsed < mcq * 2_000L) {
            notes.append("fast");
        }
        if (attempts.sameAnswersExist(quizId, studentId, mine)) {
            if (notes.length() > 0) notes.append(',');
            notes.append("identical");
        }
        return notes.toString();
    }

    private int attemptsQuestionMax(int questionId) {
        return DatabaseManager.queryInt("SELECT marks FROM questions WHERE id = ?", questionId);
    }

    public Set<Integer> attemptedQuizIds(Session session) {
        authz.requireStudent(session);
        return attempts.attemptedQuizIds(session.userId());
    }

    public List<AttemptRecord> myAttempts(Session session) {
        authz.requireStudent(session);
        List<AttemptRecord> list = attempts.findByStudentId(session.userId());
        annotate(list);
        return list;
    }

    public List<AttemptRecord> attemptsForTeacher(Session session) {
        authz.requireTeacher(session);
        List<Integer> ids = studentIds(session);
        List<AttemptRecord> list = attempts.findByStudentIds(ids);
        annotate(list);
        return list;
    }

    public List<AttemptRecord> pendingForTeacher(Session session) {
        authz.requireTeacher(session);
        List<AttemptRecord> list = attempts.findPendingSubjective(studentIds(session));
        annotate(list);
        return list;
    }

    public Map<Integer, Integer> awardedMarks(Session session, int attemptId) {
        authz.requireCanReadAttempt(session, attemptId);
        return attempts.loadAwardedMarks(attemptId);
    }

    public AttemptCheck verifyAttempt(Session session, int attemptId) {
        authz.requireCanReadAttempt(session, attemptId);
        return signer.verify(attemptId);
    }

    private void annotate(List<AttemptRecord> list) {
        for (AttemptRecord record : list) {
            AttemptCheck check = signer.verify(record.getId());
            String status = !check.valid ? "INVALID"
                : "TEACHER".equals(check.signerType) ? "VALID"
                : "SYSTEM";
            record.setIntegrity(status, check.signerType, check.fingerprint);
        }
    }

    private List<Integer> studentIds(Session session) {
        return new main.dao.ClassDAO().findByTeacherId(session.userId()).stream()
            .flatMap(c -> c.getStudentIds().stream())
            .distinct()
            .toList();
    }
}
