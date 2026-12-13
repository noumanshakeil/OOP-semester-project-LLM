# QuizSecureX

Desktop quiz for a university lab. Teachers run classes and quizzes. Students sit them in a locked full-screen window. Results are signed, the audit log is an HMAC chain, and question text is encrypted in the local SQLite file.

The original application, with plaintext passwords and no access checks, is the git tag **`v0-insecure`**. Use it only for the “before” half of a viva. See [docs/VIVA_DEMO.md](docs/VIVA_DEMO.md). The threat model is [docs/SECURITY.md](docs/SECURITY.md).

![Sign in](docs/screenshots/login.png)

## Team

| Person | Owns |
|---|---|
| **Basma** | Login, signup, student dashboard. Password hashing, lockout, the per-install invite code, keystroke risk signal, receipt UI. |
| **Abdullah** | Teacher dashboard, classes, marking, audit viewer. `Session` and `Authorizer`, the HMAC chain, Integrity Center. |
| **Nouman** | Quiz builder and the attempt screen. AES envelope encryption, the PKCS#12 keystore, Ed25519 result signatures, exam tokens, randomised order. |

Screens call services. They do not call DAOs.

## Build and run

JDK 17 or newer, and Maven.

```bat
run.bat
```

```bash
./run.sh
mvn test
java -jar target/quizsecurex.jar verify
```

`run.bat` and `run.sh` build `target/quizsecurex.jar` and start `main.app.Launcher`. `verify` checks the audit chain and the signatures without opening a window.

Data is created in the OS user profile, not in the project folder:

| OS | Folder |
|---|---|
| Windows | `%USERPROFILE%\.quizsecurex\` |
| macOS / Linux | `~/.quizsecurex/` |

That folder holds `quizpro.db`, the PKCS#12 keystore, the audit anchor, and `config.properties` (the teacher invite code). `*.db` is gitignored. The old database file remains only on the tag `v0-insecure`.

Override the folder with `-Dquizsecurex.home=...`.

### Windows installer

There is no hosted release. On a Windows PC, with a portable JDK, Maven, and WiX 3 on a drive other than `C:`:

```powershell
powershell -ExecutionPolicy Bypass -File packaging\build-installer.ps1 `
  -BuildRoot D:\dev\qsx-build `
  -JavaHome D:\tools\jdk-21 `
  -MavenHome D:\tools\apache-maven-3.9.9 `
  -WixBin D:\tools\wix314
```

Details, including why the script refuses `C:` and the user profile, are in [packaging/README.md](packaging/README.md). The installer is not code-signed. SmartScreen: More info, then Run anyway. The installed app still stores data in `%USERPROFILE%\.quizsecurex`.

## Demo accounts

Created when the database has no real users. They are fake. `demo.teacher` does not have an authenticator enrolled.

| Role | Username | Password |
|---|---|---|
| Teacher | `demo.teacher` | `Teacher#2026` |
| Student | `demo.student` | `Student#2026` |

They share the class **CS-353 Demo Section** and the quiz **Information Security Basics** (two MCQs, one written question, 180 seconds).

A new teacher needs this computer’s invite code. The first launch shows it once. It is a random value stored only in the data folder above. A signed-in teacher can show it again or replace it from the dashboard. Replacing it is an audit event. The code is not in this repository.

Passwords need 8–128 characters, at least one letter and one digit, and must not equal the username.

## Features

**Students** sign up, see quizzes for their class, and take one attempt in the locked window. MCQ marks are immediate. Written answers wait for the teacher. After submit they get a receipt: attempt id, score, signature fingerprint, chain fingerprint.

**Teachers** create classes, enrol students, build quizzes, mark written answers, and open Integrity Center.

**Anti-cheat**, unchanged: exclusive fullscreen, Windows-key tracking, focus loss, a blackout overlay, a clipboard wiper, paste blocked on written answers, and auto-submit at three violations. Those violations are also audit events. The stored count cannot pass 3. The on-screen ring is a display. Submit is accepted only with a one-time exam token that expires at the quiz time limit plus 20 seconds.

**Interface:** dark FlatLaf theme, Inter and JetBrains Mono bundled in the jar, a network behind sign-in, a password-strength meter, a lockout countdown, and a chain of blocks in Integrity Center. **Reduce motion** on the sign-in screen turns the drifting parts off.

![Intact audit chain](docs/screenshots/chain-intact.png)

![Chain broken from row 2](docs/screenshots/chain-broken.png)

## Security architecture

Short version. STRIDE, CIA, and the OWASP Top 10 for 2021 and 2025 are in `docs/SECURITY.md`.

- **Passwords** are bcrypt cost 12. Login says “Invalid username or password.” unless the account is locked. Five failures lock it in the database. The delay grows and is capped at 15 minutes.
- **Invite code** is generated per install with `SecureRandom` and kept in `config.properties` in the data folder. Students cannot choose the teacher role.
- **Session and Authorizer.** Every service method checks the caller. A quiz with `class_id = 0` is unassigned, not public.
- **Questions** are AES-256-GCM under a per-quiz key, wrapped by a master key in a PKCS#12 file outside the database. Each field has its own IV and additional data bound to the quiz, the question, and the field name. The attempt screen never receives the correct answer. Scoring runs in `AttemptService`.
- **Exam token.** 128-bit, one use, consumed in the same transaction as the attempt. Question and option order are shuffled from a stored seed.
- **Marks.** A subjective mark is a set within the question maximum, only while that answer is still pending. The total is recomputed. It is not added on top of the old score. One attempt per student per quiz.
- **Signatures.** The system Ed25519 key signs at submit. The teacher’s key, wrapped under their password, countersigns a finished attempt and signs the final written mark. A row that already fails is not re-signed. Password change re-wraps the same key.
- **Audit log.** HMAC-SHA256 chain, sequence numbers, an anchor file outside the database. Integrity Center and `verify` show the first bad row.
- **Honeytoken.** A decoy teacher account and a decoy answer-key row. A login attempt, an in-app open, or an edit or deletion of that row is a high-severity audit event and a banner in Integrity Center. A silent read from another program is not visible until the row changes.
- **Answer flags.** Implausibly fast MCQ attempts, and answers that match another student on the same quiz, are advisory notes on the teacher results table. They do not change the score.
- **Authenticator.** Optional TOTP (RFC 6238, 6 digits, 30 seconds) for a teacher. The secret is encrypted under the master key. Enrolment shows the manual key and an `otpauth` URI. `demo.teacher` is left without one.
- **Keystroke dynamics** is a risk signal only. It never replaces the password.

This is one process and a local file. It is meant to stop someone who only has the database, and a student or teacher who only uses the windows. It is not meant to stop someone who can debug the JVM or copy the whole data folder, keystore included.
