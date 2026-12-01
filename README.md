# LearnOn – Spring Boot Learning Platform

For a source-based architecture guide, domain rules, and task navigation, see
[Project context](docs/PROJECT_CONTEXT.md). Agent working instructions are in
[AGENTS.md](AGENTS.md).

## Included scope

The initial four-entity course model has been extended with course modules and
multiple-choice quizzes:

- User
- Course
- Enrollment
- Progress
- CourseModule (plain text, external link, or PDF)
- Quiz and QuizQuestion
- QuizAttempt and QuizAnswer

The React + Vite frontend provides account management, course dashboards,
learning content, and quiz authoring/attempts backed by Spring Security sessions.

## Package structure

All package names are lowercase:

```text
com.it342g02.learnon
├── controller
├── entity
├── repository
├── config
├── service
└── LearnonApplication.java
```

Security configuration is in `com.it342g02.learnon.config`.

## Domain relationships

- User 1-to-many Enrollment; Course 1-to-many Enrollment.
- User 1-to-many Progress; Course 1-to-many Progress.
- Each course belongs to the teacher who created it.
- A user can enroll in a course only once.
- A user has one Progress record per course.
- Signed-in users can switch between learner and teacher modes.
- Teachers can manage only their own courses and enrolled learners.
- Teachers can add titled text, link, and PDF modules to their courses.
- PDF files are stored in Supabase Postgres as `bytea` with a 20 MB upload limit.
- Quizzes have four choices per question and exactly one correct choice.
- Learners can start one attempt per quiz; answer changes save automatically
  before submission or the deadline, and scores and correct answers appear after grading.
- Quiz attempts are graded by a scheduled backend task; reads and saves also
  grade due attempts so results are available even if the scheduled task has
  not run yet.
- A course cannot be deleted while it has modules, quizzes, enrollments, or
  progress. Removing a learner's enrollment also removes their progress for
  that course.

Quiz questions cannot be edited or deleted after an attempt begins. Modules and
quizzes are available only to the course owner and enrolled learners.

### School demonstration flow

Teachers use a dedicated course editor to organize lessons, preview the learner view,
manage enrollments, and review quiz results. Learners mark individual modules complete;
progress and Continue learning are calculated automatically. Quiz submission locks the
final answer snapshot; scores and correct answers are released after the deadline.
Courses can be archived without deleting learner history, then restored as drafts.

See [Demo setup and walkthrough](docs/DEMO.md) for optional sample accounts and content.

## Requirements

- Java 17 or later
- Maven
- Access to the LearnOn Supabase Postgres project
- Node.js 18 or later and npm

## Configure the database

The backend targets the **LearnOn** Supabase project (`adqarmjohxhpzcmtfubn`)
through its session pooler at `aws-0-ap-southeast-1.pooler.supabase.com:5432`.
Application tables live in the private `learnon` schema. Spring Security still
handles accounts, sessions, and authorization; this migration does not use
Supabase Auth or the browser Data API.

The schema has been applied to LearnOn. On a new checkout, copy
`.env.properties.example` to `.env.properties` in the repository root and set
`DB_PASSWORD` to the password of the `learnon_app` database login. The local
configuration file is ignored by Git. It is already configured on this machine.
Environment variables `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and `DB_POOL_SIZE`
can override the defaults.

The pooled username is `learnon_app.adqarmjohxhpzcmtfubn`, and the database is
`postgres`. TLS verifies the server certificate and hostname against
`supabase/prod-ca-2021.crt`. Run commands from the repository root so the
certificate and local configuration can be found.

Schema changes are versioned in `supabase/migrations/`; Hibernate validates
the schema at startup and does not change it. See
[Supabase migration and operations](docs/SUPABASE.md) for provisioning,
credential handling, testing, and rollback details.

## Run in development

Start the backend from the project root (the folder containing `pom.xml`):

```bash
mvn spring-boot:run
```

If your terminal is already in `frontend`, run the backend with the root Maven
project explicitly selected:

```powershell
mvn -f ..\pom.xml spring-boot:run
```

Or use the frontend's npm shortcut from that folder:

```powershell
npm run backend
```

In another terminal, start the frontend:

```powershell
cd frontend
npm install
npm run dev
```

Open the Vite URL shown in the terminal (normally `http://127.0.0.1:5173`).
The frontend proxies `/api` requests to Spring Boot at `http://localhost:8080`.
Registration, sign-in, and sign-out use a server-side session and CSRF tokens.

The `No plugin found for prefix 'spring-boot'` error usually means Maven was
started from `frontend`, where there is no Maven project. Run Maven from the
project root or use `mvn -f ..\pom.xml spring-boot:run` while in `frontend`.

## Build a single Spring Boot JAR

Build the frontend first, then package the backend:

```bash
cd frontend
npm install
npm run build
cd ..
mvn package
```

The frontend build is written to Spring Boot's static resources. Run the JAR
with `java -jar target/learnon-0.0.1-SNAPSHOT.jar` and open
`http://localhost:8080`.

When deploying the JAR elsewhere, provide `DB_PASSWORD` and copy
`supabase/prod-ca-2021.crt` beneath the process working directory, or set
`DB_URL` with an absolute `sslrootcert` path. The certificate is public; the
database password must remain in the deployment's secret configuration.

## Tests

Run `mvn test` from the root for the H2-backed tests (PostgreSQL mode).
For the same suite plus a real Postgres learning-content test on Windows:

```powershell
./scripts/test-postgres.ps1 -PostgresBin 'C:/Program Files/PostgreSQL/18/bin'
```

The script creates a separate loopback-only cluster, applies the checked-in
migrations, tests PDF storage and quiz/progress behavior, and stops the cluster.
It never runs the test suite against the hosted database.

## Endpoints

### Users
- `POST /api/users`
- `GET /api/auth/csrf`
- `POST /api/auth/login` (email and password form fields)
- `GET /api/auth/me`
- `PUT /api/auth/role` (`{"role":"LEARNER"}` or `{"role":"TEACHER"}`)
- `POST /api/auth/logout`

### Courses
- `POST /api/courses` (teacher; creates a course owned by the signed-in teacher)
- `GET /api/courses` (published courses for learners; owned courses for teachers)
- `PUT /api/courses/{id}/archive` with `{ "archived": true }` (false restores a draft)
- `GET /api/courses/{id}/results` (owner-only learner progress and quiz results)
- `GET /api/courses/owned` (teacher)
- `GET /api/courses/published`
- `GET /api/courses/{id}` (published for learners; owned by teacher)
- `PUT /api/courses/{id}` (own course only)
- `DELETE /api/courses/{id}` (own course only; blocked while enrollments/progress exist)
- `POST /api/courses/{courseId}/learners?email=learner@example.com` (teacher)

### Course modules
- `PUT /api/courses/{courseId}/modules/order` with `{ "moduleIds": [2, 1] }` (all IDs exactly once)
- `GET /api/courses/{courseId}/modules` (course owner or enrolled learner)
- `POST /api/courses/{courseId}/modules` (teacher; multipart fields: `title`,
  `type` (`TEXT`, `LINK`, or `PDF`), `content` for text/link, and `file` for PDF)
- `PUT /api/modules/{moduleId}` (own course only; multipart fields as above)
- `DELETE /api/modules/{moduleId}` (own course only)
- `GET /api/modules/{moduleId}/file` (course owner or enrolled learner)

PDF uploads must have a `.pdf` filename and PDF signature. Files are stored as
Postgres `bytea`; configure the upload limit with
`learnon.upload.max-pdf-bytes` (default 20 MiB).

### Quizzes
- `POST /api/courses/{courseId}/quizzes` (teacher; JSON quiz and question data)
- `GET /api/courses/{courseId}/quizzes` (teacher or enrolled learner)
- `GET /api/quizzes/{quizId}` (teacher sees correct choices; learners do not)
- `PUT /api/quizzes/{quizId}` and `DELETE /api/quizzes/{quizId}` (teacher;
  only before any learner starts an attempt)
- `POST /api/quizzes/{quizId}/attempt/submit` (final full answer snapshot; idempotent)
- `POST /api/quizzes/{quizId}/attempt` (learner starts their single attempt)
- `GET /api/quizzes/{quizId}/attempt` (learner's own saved attempt/result)
- `PUT /api/quizzes/{quizId}/attempt` (save or revise answers before the due time)

Quiz `dueAt` values are ISO-8601 timestamps. The frontend converts the teacher's
local due date/time to an instant before sending it. Choices are numbered 1–4;
the quiz request specifies one `correctChoice` per question. Unanswered questions
are graded as incorrect. The learner's correct answers are returned only after
the due time.

### Enrollments
- `POST /api/enrollments?userId=1&courseId=1` (learner enrolls self)
- `GET /api/enrollments/user/{userId}` (learner's own enrollments)
- `GET /api/enrollments/course/{courseId}` (own course's learners, teacher)
- `DELETE /api/enrollments/{enrollmentId}` (learner leaves or teacher removes learner)

### Progress
- `PUT /api/progress` is retired (410); use module completion instead.
- `PUT /api/modules/{moduleId}/completion` with `{ "completed": true }`
- `GET /api/progress/user/{userId}/course/{courseId}`
- `GET /api/progress/user/{userId}`
- `GET /api/progress/course/{courseId}`

State-changing requests must include the CSRF token returned by
`GET /api/auth/csrf` in the response's named header.

Existing courses created before teacher ownership was added have no owner and
cannot be managed by a teacher. New courses created by a teacher are owned
automatically.

## Example request bodies

### Create user

```json
{
  "firstName": "Alex",
  "lastName": "Santos",
  "email": "alex@example.com",
  "password": "sample-password"
}
```

The role is assigned as `LEARNER` by the service. Passwords are BCrypt-hashed
before storage and omitted from JSON responses.

### Create course

```json
{
  "title": "Java Fundamentals",
  "description": "An introduction to Java.",
  "published": true
}
```

## Password storage

Registration hashes passwords with BCrypt, and state-changing requests require
CSRF tokens. Existing accounts created before password hashing was added have
plaintext passwords in the database and cannot sign in until their passwords
are reset or the development database is recreated. Do not use real credentials
in a learning project without a production security review.
