# LearnOn project context

Source baseline: `7d02b7a`, updated on 2026-12-02 for the school demonstration MVP
on `feat/mvp-learning-flow`. See [implementation contract](MVP_IMPLEMENTATION.md) and [demo guide](DEMO.md). The backend tests and live Supabase API checks
were executed during migration; see [database operations](SUPABASE.md) for
verification details. This guide describes current behavior, not a roadmap.

## Supabase workspace target

The user selected **LearnOn** for this workspace's Supabase operations.

| Setting | Value |
| --- | --- |
| Project reference | `adqarmjohxhpzcmtfubn` |
| Organization ID | `wxyiwfgqefgnbfqrbkku` |
| Region | `ap-southeast-1` |
| API URL | `https://adqarmjohxhpzcmtfubn.supabase.co` |
| Dashboard | https://supabase.com/dashboard/project/adqarmjohxhpzcmtfubn |

On 2026-12-02, the connected Supabase tools reported `ACTIVE_HEALTHY`. The
application's ten tables were created in the private `learnon` schema with RLS
and a dedicated backend role. The user requested an empty database; no MySQL
data was copied. Recheck the live state before database work. With multiple
accounts connected, use the account that lists this exact project and pass its
reference explicitly to project tools. The connector remains account-level;
`AGENTS.md` records the workspace target rather than restricting account access.

For a separate MCP client that supports project-scoped server URLs, the endpoint
is `https://mcp.supabase.com/mcp?project_ref=adqarmjohxhpzcmtfubn`, per the
[Supabase MCP setup guide](https://supabase.com/docs/guides/ai-tools/mcp).
The current session uses the already authenticated Supabase connector.

Spring Boot now connects through the session pooler at
`aws-0-ap-southeast-1.pooler.supabase.com:5432`, database `postgres`, using
`learnon_app.adqarmjohxhpzcmtfubn`. TLS verifies the host and Supabase CA.
[Database operations](SUPABASE.md) covers provisioning, secrets, and rollback.

## Product and current scope

LearnOn is a learning platform with learner and teacher modes on the same
account. Registration creates a learner; signed-in users can change modes.
Teachers create and publish courses, enroll existing learners, upload learning
materials, author quizzes, and view course progress. Learners browse published
courses, enroll, read materials, mark lessons complete, and take quizzes.

Implemented materials are plain text, HTTP(S) links, and database-stored PDFs.
Quizzes are multiple choice with a shared due timestamp and one attempt per
learner. Each CourseModule is a lesson; ModuleCompletion persists per-learner completion.
Progress totals derive from modules and submitted/due quiz attempts.

## Architecture

```mermaid
flowchart LR
    UI[React UI] --> API[api.js / fetch with cookies and CSRF]
    API --> Security[Spring Security]
    Security --> Controllers[REST controllers]
    Controllers --> Services[Transactional domain services]
    Services --> Repositories[Spring Data JPA repositories]
    Repositories --> DB[(Supabase Postgres / learnon schema)]
    Scheduler[Scheduled quiz grading] --> Services
```

Development uses Vite on `127.0.0.1:5173` (or the next available port), proxying
`/api` to `127.0.0.1:8080`. For a single application JAR, Vite builds into Spring
Boot's static resources before Maven packages the backend.

| Layer | Implementation | Source |
| --- | --- | --- |
| Backend runtime | Java 17, Spring Boot 3.4.5 | `pom.xml` |
| HTTP and validation | Spring Web, Jakarta Bean Validation | `controller/`, entity annotations |
| Authentication | Spring Security form login, server-side session, BCrypt, CSRF | `config/SecurityConfiguration.java` |
| Persistence | Spring Data JPA/Hibernate, PostgreSQL JDBC driver | `entity/`, `repository/` |
| Frontend | React/React DOM `^19.0.0`, Vite `^6.0.0`, React plugin `^4.3.4` | `frontend/package.json` |
| UI state and navigation | React hooks; manual hash routing | `frontend/src/App.jsx` |
| Styling | Plain CSS, DM Sans and Manrope from Google Fonts | `frontend/src/styles.css` |
| Tests | JUnit, Mockito, MockMvc, H2 in PostgreSQL mode, opt-in real Postgres test | `src/test/java/` |

Version ranges above come from the manifest; `frontend/package-lock.json`
records resolved frontend dependencies. There is no TypeScript, client router
library, global state library, UI component framework, or separate Node server.

## Repository map

Java paths below are relative to `src/main/java/com/it342g02/learnon/`.

| File or directory | Responsibility |
| --- | --- |
| `LearnonApplication.java` | Spring Boot entry point; enables scheduling |
| `config/SecurityConfiguration.java` | Public/protected paths, authentication handlers, CSRF, password encoder |
| `controller/` | Seven controllers for auth, users, courses, enrollment, progress, modules, quizzes |
| `service/UserService.java` | Registration, email normalization, password hashing, role switching |
| `service/CourseService.java` | Publication, teacher ownership, course CRUD and deletion guards |
| `service/EnrollmentService.java` | Self-enrollment, teacher enrollment, roster access and cancellation |
| `service/ModuleService.java` | Material validation, course access, PDF storage and retrieval |
| `service/QuizService.java` | Quiz validation, answer visibility, attempts, answer replacement and grading |
| `service/ProgressService.java` | Bulk module completion and quiz progress views; legacy manual writes retired |
| `entity/` | Nine JPA entities and `ModuleType` enum |
| `repository/` | Seven JPA repositories; questions and answers persist through their parents |
| `frontend/src/main.jsx` | React root in StrictMode; global CSS import |
| `frontend/src/App.jsx` | Session, registration/login, role switch, routing and dashboard shell |
| `frontend/src/TeacherDashboard.jsx`, `LearnerDashboard.jsx` | Dedicated dashboards, course workspace and learner flow |
| `frontend/src/LearningContent.jsx` | Module/quiz authoring and viewing, quiz attempt UI, autosave and result refresh |
| `frontend/src/api.js` | Fetch wrapper, cookies, optional CSRF header, JSON responses and status-bearing errors |
| `frontend/src/styles.css` | Global styles, learner/teacher layouts, responsive rules, reduced-motion rule |
| `frontend/vite.config.js` | API proxy and backend static-resource build output |
| `src/main/resources/application.properties` | Database, JPA, HTTP and upload configuration |
| `supabase/migrations/` | Versioned Postgres schema and hosted provisioning marker |
| `scripts/test-postgres.ps1` | Isolated local Postgres test setup, rollback/reapply and cleanup |
| `docs/SUPABASE.md` | Connection, TLS, migrations, credentials, and rollback operations |
| `README.md` | Setup instructions and endpoint examples |

The former `FrontEnd/LearnOn/` directory and `FrontEnd.zip` were removed before
this snapshot. Use `frontend/` for current frontend work.

## Data model

All entity IDs are generated `Long` values. Most relationships use lazy loading.

| Entity / table | Main fields and relationships | Constraints |
| --- | --- | --- |
| `User` / `users` | First/last name, email, password hash, role, created timestamp | Unique email; password is write-only in JSON |
| `Course` / `courses` | Title, description, published flag, teacher, created timestamp | Teacher reference is nullable for legacy data; service assigns owner on creation |
| `Enrollment` / `enrollments` | User, course, enrolled timestamp | Unique `(user_id, course_id)` |
| `Progress` / `progress` | User, course, manual lesson counts, stored lesson percentage, updated timestamp | Unique `(user_id, course_id)` |
| `CourseModule` / `course_modules` | Course, title, type, content, filename, PDF bytes, created timestamp | `TEXT`, `LINK`, or `PDF`; PDF column is `bytea` |
| `ModuleCompletion` / `module_completions` | User, module, completed timestamp | Unique `(user_id, module_id)`; module deletion cascades |
| `Quiz` / `quizzes` | Course, title, due timestamp, created timestamp, questions | Questions cascade with orphan removal |
| `QuizQuestion` / `quiz_questions` | Quiz, prompt, four choice strings, correct choice | Choice indexes are 1 through 4 |
| `QuizAttempt` / `quiz_attempts` | Quiz, learner, started/submitted/graded timestamps, score, total questions, answers | Unique `(quiz_id, learner_id)`; answers cascade with orphan removal |
| `QuizAnswer` / `quiz_answers` | Attempt, question, selected choice | Unique `(attempt_id, question_id)` |

User, course, enrollment, and manual progress timestamps use `LocalDateTime`.
Modules, quizzes, and attempts use `Instant`. Quiz due dates sent by the frontend
are converted from local input to ISO timestamps with `toISOString()`.

Course JSON hides the teacher entity and exposes `teacherName`. User passwords
are excluded from responses. Older endpoints return entities directly; module,
quiz, attempt, and progress endpoints return records defined in their services.

## Authentication and access rules

1. The UI gets `{headerName, token}` from `GET /api/auth/csrf` and restores the
   account through `GET /api/auth/me`; an anonymous 401 is expected.
2. Registration posts JSON to `/api/users`. Email is trimmed/lowercased; the
   service forces `LEARNER` and hashes the password. HTTP validation requires
   8–72 characters; the service also limits passwords to 72 UTF-8 bytes.
3. Login posts URL-encoded `email` and `password` to `/api/auth/login`, handled
   by Spring Security rather than a controller method.
4. Requests include cookies. The UI fetches a fresh CSRF token after login and
   logout. Every state-changing request requires the named CSRF header.
5. `PUT /api/auth/role` persists `LEARNER` or `TEACHER` on the user. Domain
   services reread the database role; they do not depend on updated session
   authorities for this switch.

Static entry/assets, CSRF retrieval, login, registration, and the published
course list are public. Other functional APIs require authentication. All
`/api/users/**` routes other than registration are explicitly denied by the
security filter, even though `UserController` defines read/update/delete
methods. Use `/api/auth/me` for the current user; these controller methods do
not constitute an available account-management API.

Teacher operations check both teacher mode and ownership. Learners can manage
only their own enrollment/progress and must be enrolled to access modules or
quizzes. The publication flag controls browsing/self-enrollment; module and
quiz access checks use enrollment, without rechecking publication. Teachers
can enroll learner accounts into their own unpublished courses.

## Domain behavior that future changes must account for

### Courses and enrollments

- Teachers see their own courses; learners see published courses. A teacher
  cannot use the authenticated course-detail endpoint to access another
  teacher's course, though the published listing is public.
- Enrollment targets must currently be in learner mode. Duplicate enrollment
  is rejected. Teacher enrollment by email requires an existing account.
- Course deletion is blocked while modules, quizzes, enrollments, or manual
  progress records exist.
- Archiving unpublishes a course and blocks learning/content/enrollment mutations. Enrolled
  learners retain read access. Restoring leaves the course as a draft.
- Cancellation deletes the enrollment, module completions and manual progress record. It does
  not delete quiz attempts. Re-enrolling therefore does not reset an attempt;
  its unique learner/quiz constraint still applies.
- Legacy courses without an owner cannot pass teacher ownership checks.

### Modules and PDFs

- Module titles must be nonblank and at most 150 characters after trimming.
  Text requires content; links require an absolute HTTP(S) URL with a host.
- PDF uploads require a `.pdf` filename, a `%PDF-` prefix, and a size within
  the configured limit. This is a signature check, not full PDF parsing.
- Files are held as bytes in the database and returned with inline PDF content
  disposition. API list responses contain metadata, not file bytes.
- Updating an existing PDF can retain its file if no replacement is supplied.
  Switching to text or link clears the stored PDF fields.
- Modules are listed by explicit position, then ID. Owner-only reordering validates a complete
  permutation. New modules append; completion is idempotent and learner/enrollment checked.

### Quiz attempts and grading

- Quiz titles must be nonblank and at most 150 trimmed characters. Creation or
  update requires a future deadline and at least one question, each with four
  nonblank choices of at most 500 characters and one correct choice index.
- A quiz cannot be edited after an attempt starts or its deadline passes.
  Deletion is blocked by any attempt; an expired quiz with no attempts can
  still be deleted.
- Starting an attempt after the deadline returns 410; starting a second one
  returns 409. Final submission atomically saves answers and locks further editing;
  repeated submission returns the existing result. Scores remain hidden until the due time.
- Saving reconciles the entire answer snapshot in place. Clients must send all current
  selections, not just the changed question. Duplicate/foreign question IDs
  and out-of-range choices are rejected.
- The frontend debounces answer saves by 500 ms and tracks pending, saving,
  saved, and error states. The attempt close button is disabled while a save
  is pending or running; a retry control handles save failures.
- Due attempts are graded every 30 seconds by default. Attempt reads/saves and
  learner quiz listings also grade due attempts. Late saves return the graded
  result without replacing answers. Unanswered questions earn no points.
- Teachers see correct choices when reading quiz definitions. Learner quiz
  definitions hide them; graded attempt responses reveal correct choices and
  scores. Results can be refreshed from the UI.

### Progress calculation

`ProgressService` builds a view for each enrollment, including enrollments with
no stored manual progress row. Such views can have a null ID and timestamp.

```text
totalUnits = totalLessons + totalQuizzes
completionPercentage = totalUnits == 0 ? 0
    : 100 * (completedLessons + completedQuizzes) / totalUnits
```

`totalLessons` counts modules and `completedLessons` counts their completion records.
`totalQuizzes` counts every quiz in the course. `completedQuizzes` counts submitted
attempts or attempts whose deadline has passed, regardless of score. Adding content
can lower the percentage. Legacy manual Progress rows remain in the database but
no longer drive totals; PUT /api/progress returns 410. Progress views include the
first incomplete module as `nextModuleId`/`nextModuleTitle`. Bulk outline queries
avoid loading PDF bytes for dashboards.

## Frontend flows and conventions

`App.jsx` owns session and dashboard state. Learner dashboard loading requests
published courses, own enrollments, and own progress concurrently. Teacher
loading gets owned courses; learner/results details load only in the course workspace.
Successful dashboard mutations increment a refresh counter and reload data.

Learner course links use `#/courses/{numericId}`; `#` returns to the course
list. The app listens for hash changes and derives selected course data from
the loaded dashboard. Teachers open a dedicated `#/teacher/courses/{id}` workspace with a learner preview.
There are no dedicated server routes for individual frontend screens.

`LearningContent.jsx` loads modules and quizzes together. Learner lessons use
expandable sections; links and PDFs open in a new tab. Teachers get module and
quiz forms. Quiz deadline timers notify the parent to refresh progress; quiz
results use the separate attempt refresh action.

Dashboard, editor, quiz and module components are split into focused JSX files. State uses
hooks and props. There is no local-storage account cache. CSS uses shared color
variables, responsive rules at 900/700/390 pixels, focus styling, and a
reduced-motion rule. No explicit browser-support policy is checked in.

## API map

All routes below start with `/api`. Mutations need CSRF. See controllers for
exact status codes and the README for additional request examples.

| Area | Routes | Input / access |
| --- | --- | --- |
| Account | `POST /users`; `GET /auth/csrf`; `POST /auth/login`; `GET /auth/me`; `PUT /auth/role`; `POST /auth/logout` | Registration JSON; login form fields; role JSON |
| Courses | `GET, POST /courses`; `GET /courses/owned`; `GET /courses/published`; `GET, PUT, DELETE /courses/{id}` | Course JSON: title, description, published; teacher mutations require ownership |
| Teacher enrollment | `POST /courses/{courseId}/learners?email=...` | Existing learner email; owning teacher |
| Enrollments | `POST /enrollments?userId=...&courseId=...`; `GET /enrollments/user/{userId}`; `GET /enrollments/course/{courseId}`; `DELETE /enrollments/{id}` | Self learner or owning teacher as appropriate |
| Progress | `PUT /progress?userId=...&courseId=...&completedLessons=...&totalLessons=...`; `GET /progress/user/{userId}`; `GET /progress/course/{courseId}`; `GET /progress/user/{userId}/course/{courseId}` | PUT is retired (410); automatic counts; teacher reads owned-course progress |
| Modules | `GET, POST /courses/{courseId}/modules`; `PUT, DELETE /modules/{id}`; `GET /modules/{id}/file` | Writes use multipart title, type, optional content/file; enrolled learner or owner reads |
| Quizzes | `GET, POST /courses/{courseId}/quizzes`; `GET, PUT, DELETE /quizzes/{id}` | JSON title, dueAt, questions: prompt, choices array, correctChoice |
| Attempts | `POST, GET, PUT /quizzes/{id}/attempt`; `POST /quizzes/{id}/attempt/submit` | Own enrolled learner attempt; PUT body is `{ "answers": [{ "questionId": 1, "selectedChoice": 2 }] }` |

Service failures commonly use `ResponseStatusException`; there is no custom
global error-envelope handler. The frontend reads JSON `message` or `detail`
when available and otherwise reports a generic status-based error.

## Local setup and build

Prerequisites: Java 17+, Maven, LearnOn Supabase access, Node.js 18+
and npm. There is no Maven wrapper. Maven must run from the directory containing
`pom.xml`, or with an explicit `-f` path.

| Setting | Current default |
| --- | --- |
| `DB_URL` | JDBC session-pooler URL with `sslmode=verify-full` and the bundled CA path; see `application.properties` |
| `DB_USERNAME` / `DB_PASSWORD` | `learnon_app.adqarmjohxhpzcmtfubn` / required secret |
| `DB_POOL_SIZE` | 5 maximum connections; minimum idle is 1 |
| Backend port | 8080 |
| JPA | `ddl-auto=validate`, schema `learnon`, SQL logging off, open-in-view on |
| Multipart limits | 20 MB file / 21 MB request |
| `learnon.upload.max-pdf-bytes` | 20,971,520 bytes (20 MiB) |
| `learnon.quiz.grading-interval-ms` | 30,000 ms (default in `QuizService`) |

Set database variables in the process environment or ignored `.env.properties`
in the repository root. Spring imports that properties file; plain `.env` is
not loaded. Use `.env.properties.example` for a fresh checkout. Keep the servlet
multipart limits and service PDF limit aligned when changing upload sizes.

```powershell
# Terminal 1, repository root; DB_PASSWORD must be configured
mvn spring-boot:run

# Terminal 2, repository root
cd frontend
npm ci
npm run dev
```

From `frontend/`, `npm run backend` runs Maven against `..\pom.xml`. For a
packaged application, build in this order:

```powershell
cd frontend
npm ci
npm run build
cd ..
mvn package
java -jar target/learnon-0.0.1-SNAPSHOT.jar
```

Vite empties and regenerates `src/main/resources/static/`; do not hand-edit it.
Maven does not automatically build the frontend. Deploy the public CA at
`supabase/prod-ca-2021.crt` relative to the working directory, or override the
JDBC URL with an absolute certificate path. `npm run preview` also exists,
but an integrated preview configuration was not validated in this review.

## Tests and verification

| Test class | Defined coverage |
| --- | --- |
| `UserServiceTest` | One Mockito-based unit test for encoded password storage |
| `AuthenticationFlowTest` | Two MockMvc integration tests: registration/session/logout; teacher ownership, roster, learner progress and deletion flow |
| `LearningContentServiceTest` | One integration test spanning 128 KiB PDF retrieval/access, single attempts, hidden answers, deadline grading and combined progress |
| `PostgresLearningContentTest` | Same learning-content contract on a migrated local Postgres database; skipped unless explicitly enabled |

The default integration tests use isolated H2 databases in PostgreSQL mode
with `create-drop` and schema `PUBLIC`. `PostgresLearningContentTest` runs the
same learning-content contract against a migrated local Postgres database as
`learnon_app`, with schema validation enabled. Run `scripts/test-postgres.ps1`
for all five scenarios; it also checks an empty-schema rollback/reapply and
stops its temporary cluster. Hosted Supabase data is never used by these tests.

```powershell
# All backend tests, from root
mvn test

# Select the relevant test class, from root
mvn -Dtest=UserServiceTest test
mvn -Dtest=AuthenticationFlowTest test
mvn -Dtest=LearningContentServiceTest test
```

Frontend Playwright tests exercise browser behavior with controlled API fixtures.
Run `npm run test:browser` from frontend. No lint or typecheck script is configured.
`npm run build` checks bundling; it does not verify browser behavior. For UI
changes, also exercise the relevant session, role, enrollment, module, or quiz
flow in the browser. Follow the user's memory-conscious verification rules in
the root `AGENTS.md`. Documentation-only updates do not need application builds.

## Current limitations and maintenance notes

- Schema SQL is versioned in `supabase/migrations/`. Hibernate validates it;
  an administrative connection applies changes. The backend role has DML only.
- A root Dockerfile and .dockerignore package the Java API for separate Render hosting.
  See [deployment instructions](DEPLOYMENT.md) for secrets, the Vercel proxy and verification.
  No CI workflow, Render deployment manifest, or OpenAPI specification is checked in.
- The migration started with an empty Supabase database. A later MySQL import
  must handle PDF bytes, timestamp semantics, existing IDs/identity sequences,
  and any legacy plaintext passwords separately.
- Role switching is a product behavior, not an approval-based teacher
  provisioning system. Existing enrollments and owned courses remain when the
  user switches mode.
- User profile CRUD methods exist but are blocked at the security layer;
  password reset and account editing are not exposed by the current UI/API.
- Enrollment cancellation leaves quiz history intact. A quiz with any attempt
  cannot be deleted, which can also prevent deleting its course.
- Lists remain unpaginated. Add pagination before expanding beyond demonstration-sized courses.
- Backend tests cover authentication, module completion/order/archive, quiz submission/results
  and opt-in demo seeding. The isolated Postgres suite also validates migrations, grants and
  real database behavior. These do not constitute a production-readiness assessment.

## Where to start for a task

| Task | Read first |
| --- | --- |
| Login, sessions, roles | Security configuration, `AuthController`, `UserService`, `api.js`, session handlers in `App.jsx`, `AuthenticationFlowTest` |
| Course CRUD or enrollment | `CourseService`, `EnrollmentService`, corresponding controllers/repositories, teacher/learner dashboards |
| Progress changes | `ProgressService`, `QuizRepository`, `QuizAttemptRepository`, learner course page, both integration test classes |
| Materials or PDF upload | `ModuleService`, `ModuleController`, `CourseModule`, upload properties, `LearningContent.jsx` |
| Quizzes or autosave | `QuizService`, quiz entities/repositories, `QuizController`, `LearningContent.jsx`, `LearningContentServiceTest` |
| Styling or navigation | Modern Web Guidance skill, `App.jsx`, `LearningContent.jsx`, `styles.css` |
| Packaging or configuration | `pom.xml`, `frontend/package.json`, `frontend/vite.config.js`, `application.properties`, README |

When updating this guide, verify claims against current implementation and
tests, update the source snapshot, and distinguish observed behavior from
proposals. Do not infer architectural rationale that is not recorded in source
or existing documentation.


## Web proposed requirements increment (2026-12-07)

Branch `feat/web-proposed-requirements` adds the following web-only features:

- N1: quiz questions accept 2–6 populated choices; the editor starts with four
  fields and allows two more. Blank fields are compacted in order and the correct
  answer index is remapped on the server. Two choices support True/False.
- N2: owner-only question analytics at `GET /api/quizzes/{id}/analytics`, after
  the deadline. Counts include all graded attempts (including unfinished due
  attempts); never-started learners are excluded. Unanswered questions count
  toward the percentage denominator.
- N3: one collapsible learner notifications/reminders panel. In-app only, with
  all elapsed 24/12/6/1-hour stages and graded-result notices. Events are derived
  on read, so a sleeping server catches up. Stages before enrollment or quiz
  creation are excluded. Submission stops later stages; archived courses omit
  reminders. Prior reminders remain visible after the deadline. Deadline changes
  replace derived reminder keys. Read receipts persist per user, under session
  authentication and CSRF-protected PUT `/api/notifications/read` and `/read-all`.
- N4: optional course category (80 characters), catalog keyword/category filters,
  and enrolled/available views. Search includes title, description and teacher.
- N6: system/light/dark display preference and three text sizes, saved locally.
- N9: external web/video links only; no embeds or video uploads.
- S7 lesson editing/reordering and S9 responsive web already exist and are kept.
- N5, N7, N8 and N10 are excluded. Android is outside this increment.

The landing headline is “Keep Going and Learn On!” and includes the exact
requested offline sentence as future-facing copy. This increment does not add
web offline storage, offline progress or offline quiz submission.

Apply `supabase/migrations/20261207020000_web_proposed_requirements.sql` with a
privileged connection **before** deploying this backend (Hibernate validates the
schema). It preserves existing questions, adds choices 5/6 and nullable choices
3/4, widens choice constraints, adds course categories and private read receipts.
Do not push straight to main before coordinating that migration. The existing
Vercel/Render/Supabase deployments are reused; no new deployment project is needed.

Checks: `mvn test`, `npm run build` in frontend, `npx playwright test`.
For an installed Chrome fallback: `$env:PLAYWRIGHT_CHANNEL='chrome'` before
Playwright. `scripts/test-postgres.ps1` verifies migrations and PostgreSQL test
contracts in an isolated local cluster when PostgreSQL binaries are installed.


## Web dark theme and editor polish (2026-12-07)

`feat/web-dark-mode-polish` is a frontend-only refinement. Component surfaces,
inputs, borders, text and action colors use shared CSS variables, with a dark
palette derived from the supplied design and readable muted text/control borders.
Display preferences use compact Light/Dark buttons and a three-option text-size dropdown, always visible in the top bar. Saved preferences persist; a legacy System selection resolves once to the current OS theme. Teacher details use a sticky
Save/Preview toolbar, a catalog-details card and a publishing/archive rail that
stacks on narrow screens. The 150-character title limit and existing APIs remain.
Publishing changes take effect on Save; archive/restore remain separate actions.
Content counts come from the already-loaded modules/quizzes; empty-state buttons
open existing editors. No duration, certificate, last-edited or aggregate
completion metrics are invented. Existing reorder buttons and deadline grading
rules remain unchanged. The requested landing text is retained exactly.

CourseDetailsForm tracks a saved field snapshot, reports dirty/saving/failed/saved
states, retains edits after failure, and only reports “All changes saved” after a
successful server response. Course, module and quiz drafts register unsaved state
through useUnsavedChanges. Internal links, hash-history changes, account-mode
changes, sign-out, editor cancellation and page unload warn about unsaved edits.
Native browser unload prompts are subject to the browser's interaction policy.
Archive restrictions, ownership checks and session-expiry behavior are preserved.

Validation uses the frontend build plus Playwright mocks for failed/retried saves,
leave warnings, large text, both themes, narrow layouts, and existing learning
flows. No backend migration or Android change is part of this refinement.


## Interface interaction polish (2026-12-07)

`feat/emil-interface-polish` applies the installed Emil Kowalski design-engineering
principles to shared controls. `design-polish.css` defines consistent primary,
secondary, quiet and destructive action treatments, legible badges, and stable
minimum widths for saving/submission actions. Hover colors are gated to fine
pointers; controls no longer lift on hover. Pointer presses use a 160ms ease-out
scale response, while keyboard focus and reduced-motion settings disable movement.
Coarse-pointer controls use 44px targets. Native buttons, links and selects remain;
no animation dependency, route, API, backend, database or Android change is added.
The compact Light/Dark buttons and three text-size choices are preserved.
