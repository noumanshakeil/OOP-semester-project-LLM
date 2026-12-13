package main.security.exam;

import java.util.Collections;
import java.util.List;

/** A question as shown to a student. It has no correct answer. */
public final class ExamQuestion {
    private final int id;
    private final String questionText;
    private final int marks;
    private final boolean subjective;
    private final List<String> options;

    public ExamQuestion(int id, String questionText, int marks, boolean subjective, List<String> options) {
        this.id = id;
        this.questionText = questionText;
        this.marks = marks;
        this.subjective = subjective;
        this.options = options == null ? List.of() : List.copyOf(options);
    }

    public int getId() { return id; }
    public String getQuestionText() { return questionText; }
    public int getMarks() { return marks; }
    public boolean isSubjective() { return subjective; }
    public List<String> getOptions() { return Collections.unmodifiableList(options); }
}
