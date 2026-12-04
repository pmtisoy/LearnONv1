# LearnOn Learner for Android

Native Java Android APK. Android 8.0 (API 26) or newer. Learner accounts only;
teachers continue using the website. The app uses the existing HTTPS API at
https://learn-o-nv1.vercel.app and never connects directly to Supabase.

## First use

1. Install the debug APK on an Android device. It is a development build, not a
   Play Store release; Android may ask you to allow installation from the app
   used to open the APK.
2. Sign in online with an existing account in learner mode. Enrollment is managed
   on the website. The first request can take a few minutes if Render is asleep.
3. Refresh enrolled courses and download a course. A successful download includes
   its lesson metadata, text and all PDF files. Download failures leave the prior
   completed download intact.
4. Prepare each desired quiz while online. This starts/resumes the existing one
   server attempt and downloads its questions. Preparing a quiz is explicit;
   downloading a course does not reserve every quiz.
5. Enable airplane mode to read downloaded text/PDFs, mark lessons complete and
   answer prepared quizzes. Answer selections are saved immediately to SQLite.
6. Submit final quiz answers to lock the local draft. Open Sync while connected
   before the deadline to confirm server acceptance.

## Strict quiz deadlines

**The final submission must reach the server before dueAt.** No offline grace
period was added. A locally saved draft or queued submission is not a server
submission. The app shows the distinction and keeps rejected answers locally.
Background execution is best effort, not a guarantee of meeting a deadline.
Quiz submissions sync by earliest deadline, before lesson completion records.

Editing is guarded by server-anchored monotonic device time. After a reboot or
large device-clock adjustment, reconnect before continuing a quiz. The server
remains authoritative even if a device is modified. Correct answers are never
included in prepared ungraded attempts; grading stays on the backend.

## Storage and sync

- SQLite transactions persist local completion and its outbox write together.
- Outbox entries survive process death/restart. Each queued revision has a UUID;
  an acknowledgement cannot delete a newer queued revision.
- Lesson completion uses the existing idempotent PUT endpoint. Final quiz
  submission uses the existing idempotent submit endpoint and reserved attempt.
- Android JobScheduler persists a network-constrained job across reboot and uses
  exponential backoff. Android force-stop defers background work until app launch.
  Foreground Sync uses the same serialized network queue and cookie jar.
- A 401 pauses uploads until the same learner signs in. Terminal 4xx errors retain
  the local work with an explanation; network and server failures remain queued.
- Account ID namespaces every record, file and outbox entry. Sign-out removes
  the local encrypted session, cancels the scheduled job and hides that account's
  downloads. Signing back into the same account restores its offline work.
- Session cookies use AES-GCM and Android Keystore. Passwords are never persisted.
  Backups are disabled. SQLite/PDF data uses the app-private device filesystem;
  uninstalling or clearing app data removes unsynced work.
- External website/video links need internet. They are not downloaded content.

## Build

Open this folder in Android Studio. Install Android SDK Platform 36 and Build
Tools 36.0.0. Use JDK 17+ compatible with Gradle 9.1.0 (Android Studio's JDK works).
Set ANDROID_HOME or create an ignored local.properties with sdk.dir.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

APK: app/build/outputs/apk/debug/app-debug.apk. A local debug signing key is
generated under .signing on first build and is ignored by Git. Keep that key
locally to install updates over the same debug app. Release signing and Play
Store publication require a separate user-owned signing setup.

## Verification

The debug app and instrumentation-test APK compile. Four JVM tests cover
monotonic offline time, reboot detection, clock rollback and deadline boundaries.
Device instrumentation covers local transaction rollback, account isolation,
restart durability, stale acknowledgements, deadline queue ordering, rejection
retention and Keystore encryption:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

Instrumentation execution and real learner airplane-mode/login/quiz flows still
need a physical device or working emulator. The isolated emulator on the build
host could not start because hardware acceleration is unavailable to this
session. No hosted learner records were created or changed during testing.
Android lint could not execute because the host's offline dependency cache lacks
lint-gradle 32.0.0. Run :app:lintDebug in Android Studio with dependency access.

Before release, test sign-in, full PDF download, airplane mode, process kill and
restart, a successful on-time quiz submission, a rejected late submission,
session expiration, account switching, archived courses and unenrollment.
