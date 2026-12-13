# Viva demo script

Two checkouts. The tag `v0-insecure` is the original application. The branch you are marked on is the secured one. Do the “before” half first, then come back to this branch. Do not try to open the new database with the old code, or the old database with the new code.

You need JDK 17+, Maven, and [DB Browser for SQLite](https://sqlitebrowser.org/).

## 0. Where the files are

| Version | Code | Database |
|---|---|---|
| Before | `git checkout v0-insecure` | `quizpro.db` in the project folder (it is in that commit) |
| After | this branch | `%USERPROFILE%\.quizsecurex\quizpro.db` on Windows, `~/.quizsecurex/quizpro.db` on macOS/Linux |

The secured app also keeps `quizsecurex.p12`, `keystore.secret`, `audit.anchor`, and `config.properties` in that same folder. Those are not inside the database.

Demo accounts (secured build only, obviously fake):

| Role | Username | Password |
|---|---|---|
| Teacher | `demo.teacher` | `Teacher#2026` |
| Student | `demo.student` | `Student#2026` |

The teacher invite code is not in this document. The first launch of this build shows the code for that computer once. A signed-in teacher can open **Invite code** to read it or replace it.

## 1. Before — tag `v0-insecure`

```bash
git checkout v0-insecure
```

The old `README` tells you to compile `src\main\...`. The sources in that tag actually live in `main\`. Either follow the README after copying `main` to `src\main`, or compile the `main` tree the same way with `sqlite-jdbc` on the classpath. `run.bat` matches the README, not the tag layout. That mismatch is part of the “before” story.

### 1.1 Open the database

Open `quizpro.db` in DB Browser.

- `users.password` is readable text. Say that anyone with the file can log in as that person.
- `questions.correct_answer` and `question_text` are readable.
- `attempts` has no signature column and no unique `(student_id, quiz_id)`.

Do not read real passwords aloud if the room can see a recording. Point at the column and say “this is not a hash”.

### 1.2 Login tells you which part failed

Start the old UI. Try a username that does not exist, then a real username with a bad password. The dialogs differ (“user not found” versus “invalid password”).

Sign up and choose **TEACHER**. Nothing else is asked. That account can create classes.

### 1.3 Edit a score

In the UI, take a quiz as a student (or use a row that is already in `attempts`). Note the score.

In DB Browser, change `attempts.score` and write the change. Reopen the teacher results. The new number is shown as fact. Nothing signs it, nothing chains it.

### 1.4 There is no log to delete

There is no `audit_log` table. Deleting a row leaves no gap to show.

Switch back when this half is done:

```bash
git checkout <this-branch>
```

## 2. After — this branch

```bat
run.bat
```

or

```bash
./run.sh
```

First launch prints the database path and seeds the demo class if the database is empty. Log in as `demo.teacher` / `Teacher#2026`.

### 2.1 The database no longer holds the secrets

Open `~/.quizsecurex/quizpro.db` (or the Windows path above).

- `users.password` starts with `$2a$` or `$2b$`. That is bcrypt, cost 12.
- `questions.question_text` starts with `QSX1:`. So do the options and the correct answer.
- `teacher_keys` holds a public key and a wrapped private key, not a raw private key.
- `quiz_keys` holds a wrapped per-quiz data key.
- `audit_log` has `seq`, `prev_hmac`, and `hmac`.
- `attempts` has `signature`, `signer_type`, and `chain_hmac`, and a unique index on `(student_id, quiz_id)`.

Show the folder next to the database: `quizsecurex.p12` and `audit.anchor` are not tables.

### 2.2 Login, lockout, invite

Log out. Enter `demo.student` and a wrong password. Enter `no-such-user` and anything. Both say **Invalid username or password.**

Wrong password five times on a scratch student (sign up `viva.student` / `Student#2026` first). The fifth failure says the account is temporarily locked. The right password does not get in until the lock expires. The lock is a row (`failed_attempts`, `locked_until`), so restarting the app does not clear it.

Sign up and choose **TEACHER** with no code, then with a wrong code. Both are refused. Open **Invite code** while logged in as `demo.teacher`, copy the code, and sign the new teacher up with it. **Replace code** writes `INVITE_REGENERATE` and the old code stops working. The new code is not stored in the audit row.

### 2.3 A student cannot become the teacher

Stay logged in as `demo.student`. The dashboard only lists the demo class quiz. There is no class editor, no mark button, and no Integrity Center.

If you want the code path as well, the test `studentCannotCallTeacherActions` calls `ClassService.createClass` with a student session and gets `Access denied.` An unassigned quiz (`class_id = 0`) is not a public quiz; that test is `unassignedQuizIsNotPublic`. Moving the demo student into a second teacher's class does not put the first teacher's answers on the new teacher's result list (`movedStudentDoesNotExposeAnswersToTheNewTeacher`). Unassign only clears a quiz that is actually in that class.

### 2.4 Take the demo quiz and keep the receipt

Log in as `demo.student` and start **Information Security Basics**. The timer is the quiz’s own limit (180 seconds on the seed), not a hard-coded 120 for every quiz. Questions are in an order stored with the exam session. The screen has no correct-answer field.

Submit. The dialog shows:

- score
- attempt id
- signature fingerprint
- chain fingerprint

That is the receipt. My Results repeats the fingerprint in the last column.

Switching away from the window still counts a violation, still blacks the screen, and still auto-submits at 3. Each one is also an audit event. The stored count cannot go past 3 (`violationsCapAtThree`).

### 2.5 Edit the score

In DB Browser, change `attempts.score` for that attempt. Write changes.

Log in as `demo.teacher`. Open **Integrity Center** and press **Run verification**.

The attempt row is **INVALID**. **Check receipt** with the attempt id says the signature does not match. The teacher login will not countersign a row that already fails; re-signing would bless the cheat.

Put the score back if you want the rest of the demo to look clean, or leave it broken and show the chain next.

### 2.6 Break the audit chain

Still in DB Browser, table `audit_log`.

**Delete a middle row** (not the last one). Run verification again. The panel names that sequence number as the first bad row (“missing audit row N”).

Restore the database from a copy if you took one, or delete `~/.quizsecurex` and start the app again to reseed. Then:

**Delete the last audit row only**, leave `audit.anchor` where it is, and verify again. The message says the log was truncated: the anchor still has the old count, and the first missing row is the one you deleted.

Optional, if someone suggests “just recompute SHA-256”: the test `editingARowBreaksTheChainAtThatRow` replaces a MAC with SHA-256 of the same canonical bytes and the verifier still rejects that row. The key is not in the database.

Command-line form of the same check, from the project directory:

```bash
java -jar target/quizsecurex.jar verify
```

Exit code 0 means the chain and every stored signature verified. Exit code 1 means they did not. The first bad sequence is printed.

### 2.7 Marking does not double count

As the teacher, open **Mark Answers** on a subjective attempt (the demo quiz has one written question). Award 4 out of 10 and save. The score becomes the MCQ marks plus 4, not “previous score plus 4” on every click. Saving again is refused: that answer is no longer pending. Awarding 50 on a 10-mark question is refused.

The tests that lock this in are `awardIsBoundedIdempotentAndOwned` and `tokenCannotBeReusedOrUsedAfterExpiry` (a second submit with the same token fails, and a token whose expiry was moved into the past fails).

### 2.8 Password change re-wraps the key

As the teacher, **Password** in the sidebar. Set a new password that still has a letter and a digit. Log in with the new password. The signing key unwraps. The old password does not. Existing good signatures stay valid because the public key did not change.

### 2.9 What to say if asked “what does this not stop?”

A person who can debug the JVM, or who copies the whole `.quizsecurex` folder including the keystore, is outside the model. Say that before anyone else does. The write-up is `docs/SECURITY.md`.

### 2.10 Honeytoken, flags, authenticator

In DB Browser, table `users`, find `quiz.administrator`. Try to sign in as that name. The dialog is the generic failure. Integrity Center shows a honeytoken banner, and the chain has a `HONEYTOKEN` row.

Table `decoy_answer_key` looks like a leaked mark scheme. Change `answers` and write it. Run verification. The banner reports the change. Put the original text back if you want a clean chain for the next step, or leave it and say the MAC outside the database is what noticed.

On **Student Results**, a very fast attempt shows `fast`. Two students who submit the same answers show `identical`. Those notes do not change the signed score.

**Two-factor** on the teacher sidebar enrols an authenticator. Type the manual key into the app (or the URI). `demo.teacher` is left without one so this script’s login still works. After you enrol a different teacher, sign-in asks for a 6-digit code.

### 2.11 The interface

Stay on this branch. The security behaviour above is the same; the windows are the viva’s second impression.

- Sign-in: network background, shield, strength meter under the password, **Reduce motion** if the room prefers a still screen.
- Five bad passwords: the status line counts down the lock instead of a static error.
- Start the demo quiz: the header ring is the on-screen timer. The token expiry is still what submit obeys. Fullscreen, blackout, and paste blocking are unchanged.
- After submit, the receipt is a card: score, attempt id, signature fingerprint, chain fingerprint, and a grid drawn from that fingerprint.
- Integrity Center: linked blocks. A good chain is green. After you delete or edit a log row, blocks from that sequence on are red. That is the same first-bad-row the tests assert.

Stills, if you want them on a slide: `docs/screenshots/login.png`, `chain-intact.png`, `chain-broken.png`. Regenerate with a display:

```bash
mvn -q -DskipTests package
xvfb-run -a java -cp target/quizsecurex.jar main.app.UiShots docs/screenshots
```

## 3. Tests to leave on screen

```bash
mvn test
```

The classes that match the demo:

| Test | What it proves |
|---|---|
| `editingAScoreBreaksTheSignatureAndCountersignRefusesIt` | Score edit, then a teacher unlock does not repair it |
| `deletingAMiddleRowNamesThatRow` | Exact first bad audit row |
| `truncatingTheTailMismatchesTheAnchor` | Anchor catches a shortened log |
| `editingARowBreaksTheChainAtThatRow` | SHA-256 without the HMAC key still fails |
| `ciphertextCannotBeOpenedUnderAnotherQuestionsAad` | Swapped ciphertext fails the GCM tag |
| `swappedQuestionCiphertextFailsAuthentication` | Same thing through the database |
| `studentCannotCallTeacherActions` | Student session cannot create a class or mark |
| `fiveFailuresLockTheAccount` | Lockout survives in the database |
| `tokenCannotBeReusedOrUsedAfterExpiry` | One-time token and server-side expiry |
| `keystrokeSignalEnrolsThenFlagsOutliersAndPaste` | Risk signal only; paste is flagged |
| `inviteIsRandomPerInstallAndRegenerationIsAudited` | Invite is not a published constant; replacement is logged without the code |
| `decoyLoginAndEditedAnswerKeyAreHighSeverity` | Decoy login and a changed answer-key row |
| `fastAndIdenticalAnswersAreAdvisoryFlags` | Fast and copied answers are notes, not score changes |
| `totpMatchesRfc6238AndEnrolmentIsOptional` | RFC 6238 codes; demo-style login still works without a code |
