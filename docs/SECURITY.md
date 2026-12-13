# QuizSecureX security design

This is a **single-JVM desktop application**. SQLite is a file on the same machine as the Swing UI. There is no network server. The design is aimed at three adversaries, and it says so out loud:

| Adversary | What we defend | What we do not claim |
|---|---|---|
| Someone who copies or edits `quizpro.db` | Passwords are bcrypt hashes. Question text, options, and correct answers are AES-GCM ciphertext. Scores and the audit log do not verify if rows are edited, deleted, or truncated. | A person who also steals the keystore directory can unwrap keys. |
| A student or teacher using the UI | Every service method takes a `Session` and goes through one `Authorizer`. Students cannot mint a teacher account, open an unassigned quiz, submit twice, reuse an exam token, or write their own score. | The UI and the services share a process. Recompiling the client is outside this model. |
| Brute force and bad input | Lockout after 5 failures, password rules, length and character checks, prepared statements, generic login errors. | A very slow online guess against bcrypt cost 12 is still possible; lockout makes it boring. |

**Out of scope, on purpose:** a person who controls the PC and can debug the JVM, read process memory, or replace `quizsecurex.jar`. The teacher’s signing key and the quiz data key exist in memory while they are needed to show a question or sign a result. We do not pretend otherwise.

The insecure baseline is the git tag `v0-insecure`.

## STRIDE

| Threat | Property | How it shows up here | What we did |
|---|---|---|---|
| Spoofing | Authentication | Shared lab PCs, guessed passwords, self-assigned teacher role | bcrypt cost 12, generic login error, persistent lockout, teacher invite code, optional keystroke risk signal |
| Tampering | Integrity | Edit a score or an audit row in DB Browser | Ed25519 signatures over a canonical attempt record; HMAC-SHA256 audit chain; anchor file outside the DB |
| Repudiation | Integrity | “I never submitted that” / “the log was shorter” | Signed receipt (attempt id, score, signature fingerprint, chain fingerprint); append-only sequence numbers |
| Information disclosure | Confidentiality | Copy `quizpro.db` and read the answer key | AES-256-GCM field encryption, per-quiz data key wrapped by a master key, correct answers never given to the attempt UI |
| Denial of service | Availability | Password guessing, huge pasted answers | Lockout with a growing delay, input size caps. Not a networked service, so classic network DoS does not apply |
| Elevation of privilege | Authorization | Student calls a teacher action, `class_id = 0` used to mean “everyone”, a teacher opens another teacher's attempt | `Session` + `Authorizer` on every service method; unassigned quizzes are invisible; result lists are limited to quizzes the teacher owns or whose class they teach |

## Controls, CIA, and OWASP

OWASP Top 10:2021 names are listed first. The 2025 names follow in the same row where the category moved.

| Control | CIA | OWASP 2021 | OWASP 2025 |
|---|---|---|---|
| `Authorizer` on every service method; GUI calls services, not DAOs; `class_id = 0` is not public | Integrity, confidentiality | A01 Broken Access Control | A01 Broken Access Control |
| Invite code and keystore live outside the DB; POSIX owner-only permissions where the OS allows it; dependencies pinned in `pom.xml` | Confidentiality, integrity | A05 Security Misconfiguration, A06 Vulnerable Components | A02 Security Misconfiguration, A03 Software Supply Chain Failures |
| bcrypt passwords; AES-256-GCM for quiz content; PBKDF2-wrapped teacher keys; HMAC-SHA256 audit MAC | Confidentiality, integrity | A02 Cryptographic Failures | A04 Cryptographic Failures |
| Prepared statements only; `Validator` length, type, and character checks | Integrity | A03 Injection | A05 Injection |
| Threat model written down; exam token; envelope encryption; no scoring in the UI | All three | A04 Insecure Design | A06 Insecure Design |
| Generic login error, lockout, invite code, session created only at login | Integrity, confidentiality | A07 Identification and Authentication Failures | A07 Authentication Failures |
| Signed results, HMAC chain, external anchor, receipt check | Integrity | A08 Software and Data Integrity Failures | A08 Software or Data Integrity Failures |
| Audit events for login, lockout, signup, quiz create/edit, start, submit, violations, grading, access denied, verification | All three | A09 Security Logging and Monitoring Failures | A09 Security Logging and Alerting Failures |
| Dialogs show safe messages. SQL and stack traces go to stderr, not to the student | Integrity | (covered by A04 / A05) | A10 Mishandling of Exceptional Conditions |

## Key management

App data lives in `~/.quizsecurex` (override with `-Dquizsecurex.home=`). On Windows that is `%USERPROFILE%\.quizsecurex`.

```
quizpro.db            SQLite. No keys, no plaintext questions, no plaintext passwords.
quizsecurex.p12       PKCS12 keystore. Unlocked from keystore.secret, no startup prompt.
keystore.secret       Random keystore password. Owner-read/write where POSIX works.
system.pub            System Ed25519 public key, MAC'd with the audit key.
audit.anchor          Entry count + head HMAC, itself MAC'd with the audit key.
config.properties     teacher.invite, generated on first launch. Not in the database or the repo.
```

The keystore holds three 256-bit secrets:

1. **Master key** (AES-256). Wraps a random per-quiz data key. The wrapped key’s AAD is the quiz id, so a wrapped key cannot be moved to another quiz.
2. **Audit HMAC key**. Used only as an HMAC-SHA256 key. It is stored as raw key bytes inside the PKCS12 secret-key entry.
3. **System Ed25519 seed** (32 bytes). Rebuilt into a private key on load. PKCS12 will not store a bare Ed25519 private key without a certificate, so the seed is the keystore entry and the public key is the MAC’d file beside it.

There is **no startup passphrase**. Anyone who can read the OS user profile can open the keystore. That matches the threat model: we stop a stolen database, not a stolen laptop session. Splitting the keys from the DB still means “I only copied `quizpro.db`” is not enough to read answers or forge the log.

### Quiz content

Each quiz gets a random AES-256 data key.

Each of question text, correct answer, and each option is AES-256-GCM with a fresh 12-byte IV. Additional authenticated data is the canonical encoding of `(quiz id, question id, field name)`. Swapping ciphertext between questions, or between “stem” and “correct answer”, fails the GCM tag.

The attempt screen is built from a student view that decrypts stems and options only. Correct answers are decrypted inside `AttemptService.submit` and never placed on an `ExamQuestion`.

### Teacher signing keys

On teacher signup the app generates an Ed25519 key pair (`java.security`, Java 15+).

- The public key is stored in `teacher_keys` and **signed by the system key**. Replacing the public key in the DB breaks that endorsement, so an attacker cannot swap in their own key and re-sign results.
- The private key (PKCS#8) is encrypted with AES-GCM. The AES key is PBKDF2-HMAC-SHA256, 120,000 iterations, 16-byte salt, derived from the teacher’s password. It is unwrapped into the `Session` at login and dropped on logout.
- Password change re-wraps the same private key under the new password. Results already signed stay valid because the public key does not change.

**Who signs a result**

- At submit, the **system key** signs the attempt immediately. A student cannot edit the score file before the teacher next logs in and get away with it.
- When the owning teacher’s key is unlocked, intact fully-graded system signatures are **countersigned** with the teacher key. A row that already fails verification is not re-signed.
- Grading a subjective answer checks the current signature first, replaces the mark (it does not add), recomputes the total from the answer rows, and signs the new bytes. The last pending mark is signed by the teacher; earlier partial marks stay under the system key until the attempt is complete.

The signed bytes are a length-prefixed canonical record: version, attempt id, student id, quiz id, score, total, pending, violations, timestamp, and for each answer (sorted by question id) the question id, the mark, and SHA-256 of the answer text, then the audit-chain HMAC of the submit or grade event.

### Audit chain

`audit_log` is an HMAC-SHA256 chain, not a homemade hash.

Each row’s MAC covers: sequence, timestamp, actor, role, event type, details, and the previous row’s MAC, all length-prefixed. Comparison uses `MessageDigest.isEqual`. A plain SHA-256 of the same bytes does not verify, because the verifier uses the key from the keystore.

After every committed transaction the app writes `audit.anchor`: the row count and the head MAC, plus a MAC over those two fields. Deleting the tail of the log leaves the database shorter than the anchor. Deleting a middle row breaks the sequence at that number. The Integrity Center and `AuditVerifyCli` report the first bad sequence.

If the process dies after the database commit and before the anchor write, the chain is still valid and the anchor is merely behind. The next verification repairs that. It does not repair a broken MAC or a missing row.

### Exam tokens and order

`startExam` issues a 128-bit `SecureRandom` token bound to the student, the quiz, and an expiry of `time limit + 20 seconds`. Submit runs:

```sql
UPDATE exam_sessions
SET used = 1
WHERE token = ? AND student_id = ? AND used = 0 AND expires_at > ?
```

inside the same transaction as the attempt insert. A second submit updates zero rows and is rejected. The same transaction also refuses the insert when an attempt for that student and quiz already exists, so a second live token cannot create a second row. The on-screen timer is a display; the token expiry is the decision.

Moving a quiz to another class deletes the previous class link. Unassign does nothing unless the quiz is actually in that class. Removing a student writes a `QUIZ_EDIT` audit row. A teacher who later enrols that student does not receive the previous teacher's answer text.

Question order and option order are shuffled from a stored seed so the attempt can be graded by question id, not by the position the student saw. The correct answer is compared as text, so a shuffled option list does not change the mark.

Violations are counted on the exam session, capped at 3, and written to the audit log. The submitted attempt stores that server-side count.

### Password entry

Sign-in does not show a strength meter. Create account and change password do. The meter’s required checks are the same as `Validator.password`: 8–128 characters, a letter, a digit, no control characters, and not the username. Uppercase, lowercase, a symbol, length beyond 12, a common password, and a username buried inside the password are suggestions. The server still accepts a password that only meets the required checks.

Suggest strong password uses `SecureRandom` to build 16 characters with an uppercase letter, a lowercase letter, a digit, and a symbol, skipping the look-alike characters O, 0, l, and 1. It fills both fields and reveals the password once. The eye control is FlatLaf’s reveal button, and caps-lock warning stays on.

The caret uses the same user-space advance as the painted echo character, taken from the component font. Swing’s own password view places the caret with `FontMetrics.charWidth` and steps the dots with `Font.getStringBounds` on the graphics font. At 150% display scaling those differ by about a pixel per dot, so the caret walks past the last bullet. `PasswordFieldUI` does not use the graphics font metrics for that step.

### Keystroke signal

This is a risk signal, not a second password. The password field records dwell and flight times. The profile stores only per-feature mean and second moment, encrypted under the master key. Five typed samples enrol the user.

- Low distance: continue, and fold the sample into the profile.
- Medium, or a paste (no timings): audit alert and a short extra wait.
- High: 60-second lockout and an audit event.

Programmatic logins pass no sample and are not scored. A person debugging the JVM can skip the listener; that is the out-of-scope adversary.

### Team map

The packages match the three owners so a viva can point at a file.

| Person | Area | Main types |
|---|---|---|
| Basma | Login, signup, student dashboard | `AuthService`, `PasswordHasher`, `LockoutPolicy`, `KeystrokeDynamics`, `PasswordTimingCapture`, receipt column and result dialog |
| Abdullah | Teacher dashboard, classes, marking, audit | `Session`, `Authorizer`, `AuditLog`, `AuditAnchor`, `IntegrityCenterPanel`, `IntegrityService` |
| Nouman | Quiz build and attempt | `AppKeyStore`, `FieldCipher`, `TeacherKeyVault`, `ResultSigner`, `AttemptService` tokens and shuffle, `QuizAttemptFrame` |

## Honest limitations

- Full control of the machine beats the design. Memory contains the data key while a quiz is on screen, and the keystore password is a file in the user profile.
- The anchor does not survive someone who deletes **both** the log and the anchor file and leaves an empty database. That looks like a fresh install. Truncation with the anchor still present is detected.
- Question text must be decrypted to be shown. The correct answer is not.
- bcrypt cost 12 and PBKDF2 (120,000) make login noticeably slower. That is the point.
- The legacy console `MainApp` is disabled. It used to log in on its own and skip the token.
- Anti-cheat (fullscreen, focus loss, clipboard) is unchanged and still cannot stop a kernel shortcut. Those events are now audit rows and they cannot push the stored violation count past 3.
- Keystroke dynamics will false-accept and false-reject. It never replaces the password check.
- The dark theme, the network behind sign-in, the timer ring, and the chain blocks are presentation. Reduce motion turns the drifting parts off. They do not change what is signed or what the token accepts.

## Invite code

The first launch draws a code with `SecureRandom` (`XXXX-XXXX-XXXX`, unambiguous alphabet) and stores it in `config.properties` in the data directory. The sign-in window shows it once. A signed-in teacher can show it again or replace it. Replacement is the audit event `INVITE_REGENERATE` and the new code is not written into the log. There is no published default.

## Honeytoken

`users` contains `quiz.administrator`, a teacher row whose password is a bcrypt hash of a random value that is not stored. `decoy_answer_key` contains one tempting answer list. A MAC of that row is kept in `decoy.mac` beside the database.

| What happened | What the app can see |
|---|---|
| Login attempt as the decoy account | `HONEYTOKEN` audit event, generic login error, no session |
| In-app open of the decoy quiz | `HONEYTOKEN`, then access denied |
| Edit or delete the answer-key row | Next startup or Integrity Center run writes `HONEYTOKEN` and shows a banner |
| SELECT of the row from another program, with no change | Not visible. SQLite has no read trigger. The MAC catches the change afterwards |

Normal quiz lists exclude `is_decoy = 1`.

## Answer flags

On submit, the service notes `fast` when the MCQ portion finished in under two seconds per MCQ, and `identical` when another student on the same quiz submitted the same answers. The note is stored on the attempt, shown in the teacher results **Flags** column, and written as `ANSWER_ANOMALY`. It is not part of the signed score.

## Teacher authenticator

Optional RFC 6238 TOTP: HMAC-SHA1, 6 digits, 30-second step, one step of clock skew. The 20-byte secret is AES-GCM under the master key, bound to the teacher id. Enrolment asks for one correct code before the secret is stored (`TOTP_ENROL`). Turning it off requires the password (`TOTP_DISABLE`). `demo.teacher` has no secret, so the viva login does not ask for a code. A wrong code counts toward lockout and says “Invalid authentication code.” after the password was accepted.
