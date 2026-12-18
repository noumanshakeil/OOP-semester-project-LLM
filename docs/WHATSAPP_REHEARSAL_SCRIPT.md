# WhatsApp rehearsal script — security side (3 days)

Use this in the team group while you **rehearse** adding QuizSecureX security on top of the already-built UI. Copy messages in order. Keep the casual tone; do not paste this header into the chat.

**Who says what (match SECURITY.md / viva):**

| Person | Owns |
|---|---|
| **Basma** | Login/signup, bcrypt hashing, lockout, teacher invite, keystroke risk, password rules |
| **Abdullah** | `Session` + `Authorizer`, HMAC audit chain, audit anchor, Integrity Center |
| **Nouman** | AES-GCM field encryption, PKCS#12 keystore, Ed25519 signatures, exam tokens, attempt anti-cheat |

**How to rehearse:** space messages across real days (or compress into one evening). Screenshots and DB Browser checks are optional but look stronger if you actually send them.

---

## DAY 1 — Auth hardening (Basma lead) + kickoff

### Morning — plan

**Nouman:**  
yo — UI is basically done. next 3 days we layer security on top. starting from `v0-insecure` so we can show before/after in viva

**Basma:**  
ok i’m taking login/signup side — hashing, lockout, invite code. abdullah you still on session + audit?

**Abdullah:**  
yeah. Session + Authorizer on every service call, then HMAC chain + Integrity Center. nouman crypto + signing after that?

**Nouman:**  
yep. AES on quiz content, keystore, Ed25519 receipts, one-time exam tokens. also finishing the viva slides + SECURITY.md outline tonight

**Basma:**  
cool. i’ll push hashing first so passwords aren’t sitting plaintext in the db anymore

**Abdullah:**  
don’t forget reports — we need threat model + what we *don’t* claim (stolen keystore / debugger)

**Nouman:**  
already in the draft. STRIDE + CIA + OWASP mapping. we can polish day 3

---

### Midday — Basma: password hashing

**Basma:**  
just added the password hashing feature  
passwords go through bcrypt cost 12 now. stored as `$2a$` / `$2b$`. login uses a generic “Invalid username or password.” so you can’t tell if the user exists

**Nouman:**  
nice. open DB Browser on `v0-insecure` vs current — that screenshot is slide gold

**Abdullah:**  
can you also make sure signup / change-password use the same hasher? don’t want two paths

**Basma:**  
already one `PasswordHasher`. strength meter only on create/change, not on login

**Nouman:**  
demo accounts still `demo.teacher` / `Teacher#2026` and `demo.student` / `Student#2026`?

**Basma:**  
yes — rehashed. rules are 8–128 chars, letter + digit minimum

---

### Afternoon — Basma: lockout + invite

**Basma:**  
lockout is in. 5 failed logins → `locked_until` in DB. delay grows, capped around 15 min. not just in-memory so restart doesn’t reset it

**Abdullah:**  
good — i’ll emit an audit event for lockout when my chain lands tomorrow

**Basma:**  
also teacher invite code. generated with SecureRandom, lives in `config.properties` outside the DB. students can’t self-assign TEACHER anymore

**Nouman:**  
perfect for the “elevation of privilege” row in STRIDE

**Abdullah:**  
anyone try creating a teacher without the invite?

**Basma:**  
blocked. message is boring on purpose — no hints

---

### Evening — Basma: keystroke + day-1 wrap / report notes

**Basma:**  
keystroke dynamics is wired as a *risk signal only*. dwell + flight times. it never replaces the password — viva examiners always ask that

**Nouman:**  
add that exact sentence to SECURITY.md under auth. “risk signal, not a second factor”

**Abdullah:**  
Basma can you drop 4–5 bullets for the report tonight? hashing, lockout, invite, keystroke, password rules. i’ll merge into the team report day 3

**Basma:**  
sending in the group:

• bcrypt cost 12, one hasher  
• generic login errors  
• persistent lockout after 5 fails  
• teacher invite outside DB  
• keystroke = risk only  

**Nouman:**  
day 1 done on auth. tomorrow abdullah session + audit. i’ll keep polishing the presentation outline (before/after DB shots)

**Abdullah:**  
i’ll start `Session` + `Authorizer` tonight so services stop being callable without a real login session

---

## DAY 2 — Access control + audit integrity (Abdullah lead)

### Morning — Abdullah: Session + Authorizer

**Abdullah:**  
Session + Authorizer are live. every service method takes a Session. GUI → services → DAOs — screens never touch DAOs directly

**Nouman:**  
say that in viva out loud. they love the layering

**Basma:**  
does login still create Session only after successful auth? no Session from a failed password?

**Abdullah:**  
correct. Session only at successful login. role + ownership checks on teacher vs student actions. students can’t open unassigned quizzes or write their own score

**Nouman:**  
class_id = 0 is *not* “everyone” anymore right?

**Abdullah:**  
fixed. that was a quiet privilege bug. documented under A01 Broken Access Control

---

### Midday — Abdullah: HMAC audit chain

**Abdullah:**  
HMAC-SHA256 audit chain is appending. sequence numbers, each entry MAC’d with previous. login, lockout, signup, quiz create/edit, start, submit, violations, grading, access denied, verify — all go in

**Basma:**  
can Integrity Center show the first bad sequence if someone edits a row?

**Abdullah:**  
that’s next. also external `audit.anchor` so truncating the log still fails verification

**Nouman:**  
keystore will hold the audit HMAC key — i’m wiring PKCS#12 today in parallel so your chain key isn’t sitting in the DB

**Abdullah:**  
yes please. key outside DB is the whole point

---

### Afternoon — Abdullah: Integrity Center + demo

**Abdullah:**  
Integrity Center is up on the teacher side. “Abdullah’s area” 🙂  
open it → chain intact. edit one audit row in DB Browser → it names the first bad seq. truncate the table → anchor catches it

**Nouman:**  
recording a short screen clip for slides. before = no log / editable junk. after = broken chain lights up

**Basma:**  
receipt UI on my side can show attempt id, score, signature fingerprint + chain fingerprint once nouman signs results. ready when you are

**Abdullah:**  
CLI `verify` path works too for the report appendix — “how do you check without the GUI”

**Nouman:**  
add that to VIVA_DEMO.md under audit steps. keep it copy-pasteable for us

---

### Evening — reports + presentation sync

**Abdullah:**  
my report bullets for today:

• Session created only at login  
• Authorizer on every service method  
• HMAC-SHA256 chain + external audit.anchor  
• Integrity Center + verify CLI  
• honest limit: full PC / keystore theft is out of scope  

**Basma:**  
i’ll fold my day-1 bullets into the same SECURITY.md section so we don’t have three conflicting writeups

**Nouman:**  
presentation skeleton:

1. problem / `v0-insecure`  
2. Basma auth demo  
3. Abdullah audit break demo  
4. my crypto + signed score demo  
5. what we don’t claim  

slides tomorrow night after AES lands

**Abdullah:**  
who’s speaking which part in viva?

**Nouman:**  
Basma auth, you Integrity Center + Authorizer, me encryption + signatures + anti-cheat. if they ask architecture any of us can answer the GUI→service→DAO line

**Basma:**  
deal. sleep. day 3 is crypto + polish + dry run

---

## DAY 3 — Confidentiality + signed results (Nouman lead) + polish + dry run

### Morning — Nouman: AES + keystore

**Nouman:**  
AES-256-GCM field encryption is in. questions / options / answers encrypted. per-quiz DEK wrapped by master key. AAD binds quiz id + question id + field name so you can’t swap ciphertext between fields

**Basma:**  
DB Browser on quiz content should just show `QSX1:` ciphertext now?

**Nouman:**  
yes. steal `quizpro.db` alone ≠ read the answer key. keystore is `quizsecurex.p12` + `keystore.secret` under `~/.quizsecurex`

**Abdullah:**  
audit HMAC key and system Ed25519 seed live in that same keystore too?

**Nouman:**  
yep. three secrets: master AES key, audit HMAC key, system Ed25519 seed. no startup passphrase — matches threat model (stop stolen DB, not stolen laptop session)

**Basma:**  
correct answers never sent to the attempt UI right?

**Nouman:**  
correct. decrypted only inside `AttemptService.submit`. attempt screen gets stems + options only

---

### Midday — Nouman: signatures, tokens, anti-cheat

**Nouman:**  
Ed25519 result signing done. system signs at submit; teacher can countersign. teacher private key PBKDF2-wrapped from their password, unwrapped into Session at login, dropped on logout

**Abdullah:**  
edit a score in DB Browser → signature INVALID. that’s the punchline for my Integrity Center + your receipt side by side

**Nouman:**  
one-time exam token also in — 128-bit, expiry = time limit + 20s, consumed in the same TX as the attempt. shuffle seed randomises question/option order; grading still by question id

**Basma:**  
receipt dialog showing attempt id, score, signature + chain fingerprints. looks clean on student side

**Nouman:**  
anti-cheat still the 7 layers on fullscreen attempt (focus loss, blackout, clipboard wipe, paste block, auto-submit at 3, etc.) — now they also write audit events so Abdullah’s chain sees violations

**Abdullah:**  
love that. “monitoring failures” row in OWASP is not empty anymore

---

### Afternoon — docs, slides, report freeze

**Nouman:**  
pushing final touches on `docs/SECURITY.md`, `docs/VIVA_DEMO.md`, and the report. please each send your “who owns what” one-liner for the team table so it matches the code

**Basma:**  
Basma — AuthService, PasswordHasher, LockoutPolicy, KeystrokeDynamics, login/signup + receipt UI

**Abdullah:**  
Abdullah — Session, Authorizer, AuditLog, AuditAnchor, IntegrityCenterPanel / IntegrityService

**Nouman:**  
Nouman — AppKeyStore, FieldCipher, TeacherKeyVault, ResultSigner, AttemptService, QuizAttemptFrame

**Abdullah:**  
report also needs the adversary table: stolen DB / UI-only user / brute force — and the “we do not claim” column. don’t let them think we’re selling DRM

**Basma:**  
screenshots folder: login, create account, chain intact, chain broken. enough for slides?

**Nouman:**  
enough. adding one more: encrypted fields in DB Browser. then we freeze docs — no more “drive-by” wording changes before viva

---

### Evening — rehearsal dry run (act like the viva)

**Nouman:**  
ok dry run in this chat. i’ll ask, you answer short. ready?

**Basma:**  
ready

**Abdullah:**  
go

**Nouman:**  
Q: where are passwords stored?

**Basma:**  
bcrypt hashes cost 12. never plaintext. generic login error. lockout after 5 fails persisted in DB

**Nouman:**  
Q: student edits their score in SQLite. what happens?

**Abdullah:**  
Ed25519 signature over the attempt fails verification. Integrity Center / receipt check shows invalid. audit chain is separate — if they also touch the log, HMAC + anchor catch that

**Nouman:**  
Q: someone copies only quizpro.db. can they read answers?

**Nouman (answer for himself):**  
no — AES-GCM ciphertext, keys in the keystore beside the DB. if they steal the whole `.quizsecurex` folder including keystore, threat model says that wins. we say that out loud

**Basma:**  
Q for abdullah: can the Swing screen call a DAO and skip Authorizer?

**Abdullah:**  
no. architecture rule — GUI → services → DAOs. Authorizer is on the service methods. that’s the access-control story

**Abdullah:**  
Q for basma: is keystroke a second password?

**Basma:**  
no. risk signal only. password still required. examiners love that clarification

**Nouman:**  
good. last admin bits: presentation speaking order Basma → Abdullah → Nouman. report PDF/export from SECURITY.md + AUDIT.md + viva steps. meet 10 min early tomorrow with demo accounts logged out so we start clean

**Basma:**  
locked in. don’t forget teacher invite on the machine we demo on — first launch generates it

**Abdullah:**  
and show `v0-insecure` first if time allows. contrast sells the whole project

**Nouman:**  
ship it. see you in the lab. group stays quiet unless something breaks 🫡

---

## Quick cheat sheet (keep this; don’t paste into chat)

| Day | Focus | Lead | Must-demo |
|---|---|---|---|
| 1 | Authentication | Basma | bcrypt in DB, lockout, invite fail, keystroke disclaimer |
| 2 | AuthZ + audit | Abdullah | Session/Authorizer, break chain in DB Browser, Integrity Center |
| 3 | Crypto + close | Nouman | `QSX1:` ciphertext, bad score → INVALID sig, exam token once, slides/report freeze + dry run |

**Demo accounts:** `demo.teacher` / `Teacher#2026` · `demo.student` / `Student#2026`  
**Baseline tag:** `v0-insecure`  
**Docs to keep in sync:** `docs/SECURITY.md`, `docs/VIVA_DEMO.md`, `docs/AUDIT.md`
