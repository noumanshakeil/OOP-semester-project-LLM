package main.security.exam;

import java.util.List;
import main.utils.SecurityUtil;

/** Issued at quiz start. The token is the only thing submit will accept. */
public final class ExamPaper {
    private final int quizId;
    private final String title;
    private final int timeLimitSeconds;
    private final long expiresAt;
    private final byte[] token;
    private final List<ExamQuestion> questions;

    public ExamPaper(int quizId, String title, int timeLimitSeconds, long expiresAt,
                     byte[] token, List<ExamQuestion> questions) {
        this.quizId = quizId;
        this.title = title;
        this.timeLimitSeconds = timeLimitSeconds;
        this.expiresAt = expiresAt;
        this.token = token;
        this.questions = List.copyOf(questions);
    }

    public int getQuizId() { return quizId; }
    public String getTitle() { return title; }
    public int getTimeLimitSeconds() { return timeLimitSeconds; }
    public long getExpiresAt() { return expiresAt; }
    public byte[] getToken() { return token; }
    public List<ExamQuestion> getQuestions() { return questions; }
    public String tokenFingerprint() { return SecurityUtil.fingerprint(SecurityUtil.sha256(token)); }
}
