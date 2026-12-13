package main.model;

import java.util.*;

public class Quiz {
    private int id;
    private String title;
    private int classId;          // 0 = not assigned to a class (students cannot open it)
    private int ownerId;
    private int timeLimitSeconds = 120;
    private long opensAt;
    private long closesAt;
    private List<Question> questions;

    /** Legacy constructor — no class restriction. */
    public Quiz(int id, String title) {
        this(id, title, 0);
    }

    /** Full constructor used when creating a class-assigned quiz. */
    public Quiz(int id, String title, int classId) {
        this.id        = id;
        this.title     = title;
        this.classId   = classId;
        this.questions = new ArrayList<>();
    }

    public int    getId()      { return id; }
    public String getTitle()   { return title; }
    public int    getClassId() { return classId; }
    public int    getOwnerId() { return ownerId; }
    public int    getTimeLimitSeconds() { return timeLimitSeconds; }
    public long   getOpensAt() { return opensAt; }
    public long   getClosesAt() { return closesAt; }

    /** Called by QuizDAO after insertion to stamp the generated ID. */
    public void setId(int id)           { this.id = id; }
    public void setTitle(String title) { this.title = title; }
    public void setClassId(int classId) { this.classId = classId; }
    public void setOwnerId(int ownerId) { this.ownerId = ownerId; }
    public void setTimeLimitSeconds(int seconds) { this.timeLimitSeconds = seconds; }
    public void setWindow(long opensAt, long closesAt) {
        this.opensAt = opensAt;
        this.closesAt = closesAt;
    }

    public void addQuestion(Question q) {
        if (q == null) throw new IllegalArgumentException("Question cannot be null");
        questions.add(q);
    }

    public List<Question> getQuestions() { return questions; }

    @Override public String toString() { return title; }
}
