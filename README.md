# QuizSecureX

A desktop quiz for a university lab, built with Java Swing and SQLite. Teachers run classes and quizzes. Students sit them in a locked full-screen window. This branch adds a real security layer under that UI: bcrypt passwords, envelope encryption, signed results, and an HMAC audit chain.

The original application, with plaintext passwords and no access checks, is the git tag **`v0-insecure`**. Use it only for the “before” half of the viva. See [docs/VIVA_DEMO.md](docs/VIVA_DEMO.md).

The design, the threat model, and what we do **not** claim to stop are in [docs/SECURITY.md](docs/SECURITY.md).

The interface is a dark FlatLaf theme (Inter and JetBrains Mono, bundled under `src/main/resources/fonts`). Login draws a slow network behind a shield. The password field has a strength meter. A lock paints a countdown. Integrity Center draws the audit chain as linked blocks that turn red from the first bad row. The receipt is a card with a fingerprint grid, and the exam timer is a ring. **Reduce motion** on the sign-in screen skips the drifting background, the shield pulse, the card tilt, and the chain reveal. Anti-cheat is unchanged: fullscreen, focus loss, blackout, and clipboard/paste blocking still run inside the same window.

![Sign in](docs/screenshots/login.png)

![Intact audit chain](docs/screenshots/chain-intact.png)

![Chain broken from row 2](docs/screenshots/chain-broken.png)

## Team

| Person | Owns |
|---|---|
| **Basma** | Login, signup, student dashboard. Password hashing, lockout, teacher invite code, keystroke risk signal, receipt UI. |
| **Abdullah** | Teacher dashboard, classes, marking, audit viewer. `Session` and `Authorizer`, the HMAC chain, Integrity Center. |
| **Nouman** | Quiz builder and the attempt screen. AES envelope encryption, the PKCS#12 keystore, Ed25519 result signatures, exam tokens, randomised order. |

The split in code is `main.security.auth` (Basma), `main.security.authz` and `main.security.audit` (Abdullah), and `main.security.crypto` plus `AttemptService` (Nouman). The Swing screens call services. They do not call DAOs.

## Run

JDK 17 or newer, and Maven.

**Windows**

```bat
run.bat
```

**macOS / Linux**

```bash
chmod +x run.sh
./run.sh
```

That builds `target/quizsecurex.jar` and starts `main.app.Launcher`.

Check the audit chain and the signatures without opening the window:

```bash
mvn -q -DskipTests package
java -jar target/quizsecurex.jar verify
```

Tests:

```bash
mvn test
```

Data is created in the OS user profile, not in the project folder:

| OS | Folder |
|---|---|
| Windows | `%USERPROFILE%\.quizsecurex\` |
| macOS / Linux | `~/.quizsecurex/` |

`quizpro.db` is the database. `quizsecurex.p12`, `keystore.secret`, `system.pub`, `audit.anchor`, and `config.properties` sit beside it and are not tables. `*.db` is gitignored. The old committed `quizpro.db` was removed from the tree; it is still on the tag `v0-insecure`.

Override the folder in tests or for a second copy with `-Dquizsecurex.home=...`.

## Demo accounts

Created automatically when the database has no users. They are fake.

| Role | Username | Password |
|---|---|---|
| Teacher | `demo.teacher` | `Teacher#2026` |
| Student | `demo.student` | `Student#2026` |

The teacher is enrolled with the student in **CS-353 Demo Section**, which has one short quiz, **Information Security Basics** (two MCQs and one written question, 180 seconds).

A new teacher account needs the invite code **`TEACH-QUIZ-2026`**. It is stored in `config.properties` in the app-data folder, not in SQLite. Students cannot pick the teacher role.

Passwords need 8–128 characters, at least one letter and one digit, and must not equal the username.

## What the security layer does

Short version. The full mapping to STRIDE, CIA, and OWASP Top 10 (2021 and 2025) is in `docs/SECURITY.md`.

- **Passwords** are bcrypt cost 12. A non-bcrypt legacy row does not match and does not crash. Five failures lock the account in the database; the delay grows and is capped at 15 minutes. Login always says “Invalid username or password.” unless the account is locked.
- **Session**. Login returns a `Session`. Every service method asks one `Authorizer` for role and ownership. A quiz with `class_id = 0` is unassigned, not public.
- **Questions** are AES-256-GCM under a per-quiz data key, wrapped by a master key in the PKCS#12 keystore. Each field has a random 12-byte IV and additional data bound to the quiz id, question id, and field name. The attempt UI never receives the correct answer. Scoring runs in `AttemptService`.
- **Exam token**. Start issues a 128-bit token tied to the student, the quiz, and `time limit + 20 seconds`. Submit consumes it with `UPDATE ... WHERE token=? AND used=0 AND expiry>now` in the same transaction as the insert. Question and option order are shuffled from a stored seed.
- **Marks**. Subjective marking sets the mark (0 through the question maximum) only while it is still pending, then recomputes the attempt total. It does not add onto the old score. `(student_id, quiz_id)` is unique.
- **Signatures**. The system Ed25519 key signs the attempt at submit. The quiz owner’s key, unlocked from their password, countersigns intact finished attempts and signs the final subjective grade. A row that already fails is not re-signed. Password change re-wraps the same teacher key.
- **Audit log**. HMAC-SHA256 chain, sequence numbers, one transaction per append. The head hash and the entry count are in `audit.anchor`, outside the database. Integrity Center (teacher sidebar) and the `verify` command show chain status, the first bad row, invalid signatures, and a receipt check.
- **Receipt**. After submit the student sees the attempt id, score, signature fingerprint, and chain fingerprint.
- **Keystroke dynamics** (risk signal only). Dwell and flight statistics, encrypted, never the password. Low proceeds, medium waits and writes an audit event, high locks for a minute. A paste has no timings and is flagged. It does not replace bcrypt.

The seven anti-cheat layers on the attempt window are unchanged: exclusive fullscreen, Windows-key tracking, focus loss, blackout overlay, clipboard wiper, paste blocked on the written answer, and auto-submit at three violations. Those violations are now also audit events, and the stored count is capped at 3.

## Layout

```
src/main/java/main/
  app/            Launcher, disabled console MainApp, DemoSeeder, AuditVerifyCli
  gui/            Swing screens, including Integrity Center
  service/        Auth, class, quiz, attempt, integrity
  dao/            Prepared statements only
  security/
    auth/         bcrypt, lockout, keystroke sample
    authz/        Session, Authorizer
    audit/        HMAC chain, anchor, chain report
    crypto/       Keystore, AES-GCM, teacher keys, result signatures
    exam/         Paper, receipt, verification result
src/test/java/main/security/    Tamper, lockout, token, AAD, and chain tests
docs/SECURITY.md
docs/VIVA_DEMO.md
```

Build: Maven (`pom.xml`). Runtime dependencies are `sqlite-jdbc` and `at.favre.lib:bcrypt`. The shaded jar is `target/quizsecurex.jar`.

## Honest limits

This is one process on one computer. It is meant to stop someone who only has the `.db` file, and a student or teacher who only has the windows on screen.

It is not meant to stop someone who can debug the JVM or copy the whole `.quizsecurex` folder, keystore included. Question text is decrypted in memory while it is on screen. The correct answer is not given to that screen. Details and the STRIDE table are in `docs/SECURITY.md`.
