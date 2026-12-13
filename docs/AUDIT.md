# QuizSecureX 1.0.1 audit

Reviewed: services, schema, `Session` / `Authorizer`, grading, the exam token and server timer, AES-GCM envelopes, the keystore, Ed25519 signing, the HMAC chain and anchor, receipts, TOTP, lockout, the invite code, and `verify`. Fixes use the JDK (`SecureRandom`, `MessageDigest.isEqual`, `Cipher`, `Signature`). No custom crypto.

Severity is what a person can do through the UI or by calling a service method in this process. Editing the database file directly is the threat the signatures and the chain already cover, and it is not counted again here.

## Fixed

### 1. Medium — a new teacher could read another teacher's answers

**What was wrong.** `attemptsForTeacher` and `pendingForTeacher` loaded every attempt belonging to students currently in the teacher's classes. Enrolment moves a student out of the old class (`removeStudentFromAll`). After that move, the new teacher's result list included the old attempt, and the row carries the answer text.

**Fix.** Both lists join `quizzes` and `classes` and keep a row only when `owner_id` or the class's `teacher_id` is the signed-in teacher. Decoy quizzes are excluded. Reading or grading a specific attempt still goes through `Authorizer.requireCanReadAttempt` / `requireCanGrade`.

**Test.** `AccessAuditTest.movedStudentDoesNotExposeAnswersToTheNewTeacher`

### 2. Medium — unassign could clear a quiz that was not in that class

**What was wrong.** `unassignQuizFromClass` set `quizzes.class_id` to 0 whenever the teacher owned both the class argument and the quiz. Passing a second class the same teacher owns removed the quiz from the class it was actually in, and left the old `class_quizzes` row behind. `assignQuizToClass` added a new link and did not delete the previous one, so one quiz could be tied to two classes while `class_id` named only one.

**Fix.** Unassign throws unless `class_id` is that class. Assign deletes the previous class link before writing the new one.

**Test.** `AccessAuditTest.unassignDoesNotClearADifferentClassAndReassignDropsTheOldLink`

### 3. Low — removing a student was not audited

**What was wrong.** Enrolment wrote a `QUIZ_EDIT` row. Removal did not, so the chain could not show who dropped a student.

**Fix.** `removeStudentFromClass` appends `QUIZ_EDIT` with `remove class=…;student=…` in the same transaction as the delete.

**Test.** `AccessAuditTest.removingAStudentIsWrittenToTheAuditLog`

### 4. Low — class DAO failures included the SQL driver text

**What was wrong.** `ClassDAO` threw `RuntimeException` with `e.getMessage()`. A foreign-key failure would put `SQLITE_CONSTRAINT_FOREIGNKEY` into a dialog if it reached the UI.

**Fix.** Those paths use `DatabaseException.safe`, which logs the driver text and returns a fixed sentence.

**Test.** `AccessAuditTest.classWriteFailureDoesNotLeakSql`

### 5. Low — a second live exam token failed as a database error

**What was wrong.** Submit checked `hasAttempted` before the transaction. Two unused tokens (a start/start race, or a row inserted beside the live token) could both pass that check. The unique index `ux_attempt_student_quiz` then aborted the second insert as a generic database error after `consume` had already marked the token used. The transaction did roll back, so the token was not lost, but the message was not the one the UI expects.

**Fix.** After `consume`, inside the same transaction, submit checks `hasAttempted` again and throws `InvalidInputException` ("already completed") before insert. The unique index remains the backstop.

**Test.** `AccessAuditTest.aSecondLiveTokenCannotInsertAnotherAttempt`

## Checked and left as they are

These were reviewed and already behave as the docs say. Existing tests cover them.

| Area | Result |
|---|---|
| Student opens another class's quiz | `AccessDAO.hasAccess` requires enrolment in that quiz's class. `unassignedQuizIsNotPublic` and the new stranger check. |
| Student reads another student's attempt | `requireCanReadAttempt` compares `student_id`. |
| Teacher grades another teacher's attempt | `requireCanGrade` then `requireOwnsQuiz`. `awardIsBoundedIdempotentAndOwned`. |
| Regrade adds marks | `awardPending` updates only `manual_score = -1`, then recomputes the total from the answer rows. A second save is refused. |
| Double submit of one token | `UPDATE … WHERE used = 0 AND expires_at > ?` returns 0 the second time. `tokenIsSingleUse`. |
| Server timer | Expiry is `start + limit + 20s` (`TimerUtil`). The on-screen ring is not consulted. `closedWindowIsRejected`. |
| AES-GCM | A fresh 12-byte IV per encryption. AAD is `canonical(quizId, questionId, field)`. Swapping ciphertext fails the tag. `swappedQuestionCiphertextFailsAuthentication`. |
| Ed25519 | System key signs at submit. Teacher countersigns only a fully graded, still-valid row. Tampered `score` fails verify. |
| HMAC chain | Length-prefixed HMAC-SHA256. The anchor file is outside the DB. Truncation and a broken middle row are reported. A longer chain with a matching head repairs a stale anchor. |
| Receipt | Attempt id, score, signature fingerprint, chain fingerprint. Anomaly notes are not in the signature. |
| TOTP | RFC 6238 HMAC-SHA1, 6 digits, ±1 step, compared with `MessageDigest.isEqual`. A wrong code uses the database failure count. |
| Lockout | 5 failures, delay stored in `locked_until`. Unknown users pay a dummy bcrypt. One error string. |
| Invite | SHA-256 of both sides, then `MessageDigest.isEqual`. The code is not written into the audit row. |
| `verify` | `AuditVerifyCli` checks the chain and every attempt signature and exits non-zero on failure. |

## UI walkthrough

Checked under Xvfb on a fresh data directory with `demo.teacher` / `Teacher#2026`, `demo.student` / `Student#2026`, and a teacher signup that used the install invite. Screenshots are in the run artifacts (`ui-before` and `ui-after`).

| What was wrong | Fix |
|---|---|
| Selected tables, class rows, and MCQ options used a light fill (`#E8EEFF`) with the light body text, so a selection disappeared | Selection and selected options use `#24345C` with the light text colour |
| The written-answer banner was a light yellow card with brown text, and several labels used Segoe UI, which this build does not ship | Banner, question text, and headings use the dark palette and the bundled Inter faces |
| Sidebar and window titles said QuizPro | They say QuizSecureX |
| The student quiz card clipped "Information Security Basics", and arrows and emoji that are not in Inter drew as missing glyphs | The card wraps the title. Buttons and navigation use words the bundled font can draw |
| A locked Sign In button still painted as an active primary button | A disabled button paints muted and does not take the hand cursor colour |

## Deferred

| Item | Why it stays |
|---|---|
| A silent `SELECT` of the honeytoken row in DB Browser | The app sees a login, or a change to the row, because the MAC lives in `decoy.mac`. SQLite has no read trigger the app can trust. Detecting a read would mean a custom engine. |
| Revising a subjective mark after it is saved | The first award is signed. A second write is refused so a click cannot add marks. A correction flow would need its own signed event; the viva script treats the refusal as the control. |
| Anomaly notes inside the signature | They are advisory (`fast`, `identical`) and must not change the signed score. Documented in `SECURITY.md`. |
| Two threads sharing one SQLite connection | The UI calls services on the Swing thread. The connection is not a pool. The unique attempt index is what stops a second row if two submits do overlap. |
| Full control of the PC or a debugger | The keystore password is a file, and decrypted questions are in memory while a quiz is open. This is the out-of-scope adversary in `SECURITY.md`. |
| Scannable TOTP QR | Enrolment shows the manual key and the `otpauth` URI. A drawn QR that did not scan would be worse than none. |
| Password policy stricter than letter + digit | The meter may suggest uppercase, a symbol, or a longer password. `Validator.password` is still the rule the server enforces, so the hint does not reject what signup accepts. |
