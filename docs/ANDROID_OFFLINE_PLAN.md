# Learner Android app and offline learning

## Confirmed scope

Build an installable Android APK for learner accounts. Keep the teacher web app,
Spring session authentication, course ownership rules and private Supabase schema.
The mobile app talks to Spring over HTTPS; it never contains database credentials.

Learners sign in online, download enrolled courses, read downloaded materials,
record lesson completion and answer downloaded quizzes offline. Changes survive
process death and device restarts, then sync when connectivity and authentication
are available. New enrollment and initial login require a connection.

## Architecture

- Native Android app under mobile/android, independent of the Vercel build.
- Local database is the app UI's source of truth. Store account-scoped course
  metadata, ordered modules, quizzes, answer drafts, progress and an outbox.
- Background sync uses Android JobScheduler with a connected-network constraint and
  bounded exponential retries. A foreground Sync action uses the same queue.
- Keep session cookies in app-private encrypted storage using Android Keystore.
  Keep passwords in memory only. Refresh CSRF before writes and after login.
- Persist each local mutation and its outbox item in one database transaction.
  Distinguish saved locally, pending sync, synced, sign-in required and rejected.
- Downloads become available only after every requested asset is written and
  verified. Interrupted downloads must not leave a course marked fully available.
- Store PDF files privately and render offline in-app. External link targets,
  streamed videos and third-party websites require a connection unless separately
  supported; a downloaded link URL is not downloaded website content.
- Logout/account switching must not send one learner's queued changes as another
  learner. Warn before discarding unsynced work; account caches remain isolated.

## Quiz policy: strict server deadline selected

The user selected strict server receipt before dueAt. No sync grace, new offline
reservation schema or delayed answer-release policy is implemented. The existing
start-attempt endpoint reserves each quiz online, and the existing submit endpoint
accepts/rejects queued final answers. The alternate grace design below is retained
only as a record of the option considered; it is not the implemented policy.

The current API starts one attempt online, locks quiz editing once an attempt
exists, rejects final submission after dueAt, and grades/reveals answers at dueAt.
An offline client cannot simply replay its existing POST after the deadline.

Options considered:

1. Strict deadline: server must receive the final submission before dueAt.
   Offline answers remain saved but may be rejected if reconnecting too late.
2. Sync grace: reserve an offline attempt online before dueAt and allow its final
   snapshot to arrive until dueAt plus the chosen grace (proposed 24 hours).

For sync grace, reserve the one attempt and immutable quiz version on the server
before download. Server receipt time determines the hard sync cutoff. Device
timestamps are advisory: offline clients cannot prove when work was completed.
The app locally stops editing at its estimated deadline, but that is not tamper
proof. Reboot/clock rollback requires online time validation before continuing.

Correct answers must never be packaged for offline work. If late syncing is
allowed, suppress answer release for the quiz while offline submissions are
still eligible; otherwise an online account could reveal the answers before
offline submissions sync. Define and document the teacher-facing result delay.

## Backend additions only if a future grace policy is requested

- Add an authenticated learner-only course download endpoint with a version,
  server timestamp, enrollment check and learner-safe quiz DTOs.
- Add an offline quiz reservation endpoint. Reserve one immutable attempt under
  the existing course lock; retrying a reservation returns the existing result.
- Add an idempotent offline submission endpoint bound to learner, quiz, version,
  attempt and submission UUID. Replays return the original outcome; a conflicting
  second payload must not replace accepted answers.
- Model offline reservations and receipts with additive migrations and RLS grants
  for the existing backend role. Keep direct anon/authenticated access denied.
- Update deadline grading, result visibility and progress consistently with the
  selected policy. Preserve existing online attempt behavior where possible.
- Recheck enrollment, archive and account mode during sync. Explicitly reject
  removed/archived content and retain local work with an actionable explanation.

## Delivery sequence

1. Strict policy confirmed. Reuse current learner APIs without changing the
   deployed backend or schema.
2. Build Android login, downloaded-course library, ordered lessons, text/PDF reader
   and local progress/outbox.
3. Add quiz reservation/download, durable autosave, final local submission and
   idempotent sync. Show pending grading; never fabricate an offline score.
4. Add reconnect/re-authentication and account isolation tests.
5. Produce and install a debug APK; run airplane-mode and force-stop tests on a
   device/emulator. Keep release signing keys outside Git.

## Acceptance checks

- Download online, enable airplane mode, restart app and read text/PDF lessons.
- Mark lessons complete offline; restart and retain progress and pending status.
- Answer a reserved quiz offline; force-stop and recover every committed answer.
- Final submission locks the local attempt and survives restart.
- Interrupt sync after server acceptance; retry without duplicate attempts or
  changed submission timestamps/grades.
- Expired session pauses writes and preserves the outbox until the same learner
  signs in. Another account cannot view or upload the first account's work.
- Deadline/grace boundaries, clock rollback, archive, unenrollment and changed
  quiz version produce explicit outcomes rather than silently losing work.
- Correct answers are absent from downloadable payloads and hidden until the
  selected policy permits release.

The Android implementation and build instructions are in mobile/android. Debug
APK packaging and JVM deadline tests pass. Device instrumentation is compiled but
not executed because the host emulator cannot access hardware acceleration.
No production schema or backend source change was needed.
