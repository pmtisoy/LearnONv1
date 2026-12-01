# LearnOn demonstration

The `demo` Spring profile creates a small, usable course through LearnOn's normal
services. It is disabled in a normal startup. There is no seed HTTP endpoint,
default password, database reset, or runtime download of seed assets.

## Start deliberately

Apply the current migrations using the normal privileged migration workflow
first; the application still uses `ddl-auto=validate`. Configure the usual
database connection as described in [SUPABASE.md](SUPABASE.md). The profile writes
to that configured database, so check the target before enabling it. For this
workspace, the Supabase target is LearnOn (`adqarmjohxhpzcmtfubn`).

From the repository root in PowerShell, read a password without echoing it or
placing it in shell history, pass it to the application process, and remove the
environment variable when the process exits:

```powershell
$demoSecret = Read-Host 'Choose the demonstration account password' -AsSecureString
$env:LEARNON_DEMO_PASSWORD = [System.Net.NetworkCredential]::new('', $demoSecret).Password
try {
    mvn spring-boot:run '-Dspring-boot.run.profiles=demo'
} finally {
    Remove-Item Env:LEARNON_DEMO_PASSWORD -ErrorAction SilentlyContinue
    $demoSecret.Dispose()
}
```

The password must be nonblank, at least 8 characters, and at most 72 UTF-8 bytes
(BCrypt's limit). The runner requires the **process environment variable**, even
on a repeat run; a property file or command-line password does not substitute for
it. Missing or invalid input fails startup before seed writes. All three new
accounts receive this password, hashed by the existing registration service.
The seed never logs the password. Keep it out of source control and shared logs.

Run the frontend from `frontend/` with `npm ci` and `npm run dev`, then use the
local URL Vite prints. If using a packaged frontend, build it with `npm run build`
before starting the backend. Subsequent ordinary starts use `mvn spring-boot:run`
without the demo profile or demo password; the demonstration data remains.

## Seeded accounts and course

| Account | Email | Initial state |
| --- | --- | --- |
| Elena Santos | `demo.teacher@learnon.example` | Teacher and course owner |
| Maya Reyes | `demo.maya@learnon.example` | Enrolled; 3 of 3 lessons complete; quiz submitted |
| Luis Garcia | `demo.luis@learnon.example` | Enrolled; 1 of 3 lessons complete; quiz not started |

These reserved `.example` addresses are fictional. Use the password supplied at
the **first successful seed**. Changing the environment value later does not
change any existing password or account role.

The published course is **Your first website: HTML, CSS, and accessible links**:

1. **Give your page a meaningful structure**: a text lesson and practice exercise.
2. **Style and explore your first website**: a link to MDN's first-website guide.
3. **Review your accessible page checklist**: a generated, one-page PDF stored in
   the database and served through the normal authorized PDF endpoint.

The **Web foundations checkpoint** has three multiple-choice questions and a
deadline seven days after the first seed. Maya's submitted answers will earn 2/3
when the deadline is reached; scores and correct answers remain hidden until
normal grading. Luis has an untouched attempt available before the deadline.
Initial overall progress is Maya 100% and Luis 25%: three lessons plus one quiz,
with a submitted quiz counting as completed independently of its eventual score.

## Suggested walkthrough

1. Sign in as Elena. Open the course editor, inspect its three ordered lessons,
   preview the text/link/PDF, and open the roster/results view. Explain Maya's
   submitted status and Luis's remaining work.
2. Sign out and sign in as Luis. Use continue learning, open the link and PDF,
   mark each remaining lesson complete, and observe progress update.
3. Start the checkpoint, choose answers, save or leave and return to demonstrate
   persistence, then submit. Submission locks answers; score visibility still
   follows the deadline.
4. Sign in as Maya to show the already-submitted attempt and completed course.
   Sign back in as Elena to inspect the updated results.
5. To demonstrate grading during a short session, create an additional quiz with
   a near-future deadline through the teacher UI, answer it as a learner, and
   wait until the deadline. Refresh the attempt/results. The normal scheduler
   also grades due attempts (30-second default interval). Do not edit database
   timestamps to force the seeded checkpoint to grade.
6. Optionally demonstrate course archiving and restoration. An archived course
   leaves the catalog and prevents learning mutations; restoring leaves it a
   draft until the teacher publishes it again.

The initial checkpoint deadline is never extended by restarting. After it passes,
create a new quiz for a fresh attempt demonstration. Added quizzes change the
progress denominator, so the initial percentages above will then differ.

## Repeat runs, collisions, and failure recovery

The accounts, course, enrollments, modules, completion records, quiz, answers and
submission are created in **one transaction**. A failure rolls back all seed
writes. Retry after fixing the underlying failure. Database uniqueness protects
against concurrent starts: a competing startup may fail and roll back; retry it
after the successful startup finishes.

On restart, the seeder requires all three dedicated emails, exactly one course
with the expected title owned by the demo teacher, the three named lesson types,
both enrollments, and Maya's submitted or graded three-question checkpoint.
A recognized dataset logs that it is already complete and returns without
writes. It never resets progress, roles, passwords, deadlines, publication, or
archive state. Recognition only permits a read-only no-op; it grants no authority
to change existing accounts.

If even one demo email already exists without this complete structure, startup
fails safely. No existing account is adopted, promoted, overwritten, or deleted,
and no missing pieces are silently inserted. This also applies if someone edits
the course/lesson/checkpoint names or removes required content/enrollment after
a demonstration. Start **without** the demo profile to keep using those
intentionally edited records. Inspect collisions manually; use
a separate empty development database for a pristine demo instead of deleting
existing rows or reusing unrelated accounts.

## Verification

From the repository root, run the focused tests:

```powershell
mvn '-Dtest=DemoSeedServiceTest,DemoSeedRunnerTest' test
```

These tests use isolated H2 data and generated test passwords. They cover the
profile gate, environment-only password sourcing, missing/invalid passwords,
double seeding, existing-account preservation, partial and complete email
collisions, modified content, ordered lessons/PDF delivery, completion/submission
state, hidden answers, and transaction rollback after a late seed failure. They
do not activate the profile against the configured Supabase database.
