package main.security.audit;

public enum AuditEventType {
    LOGIN_SUCCESS,
    LOGIN_FAILURE,
    LOCKOUT,
    SIGNUP,
    QUIZ_CREATE,
    QUIZ_EDIT,
    QUIZ_START,
    QUIZ_SUBMIT,
    VIOLATION,
    GRADING,
    ACCESS_DENIED,
    VERIFICATION_RUN,
    PASSWORD_CHANGE,
    KEYSTROKE_ALERT,
    COUNTERSIGN
}
