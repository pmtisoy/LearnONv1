# LearnOn project context

Read [docs/PROJECT_CONTEXT.md](docs/PROJECT_CONTEXT.md) for the architecture,
domain rules, API map, development workflow, and known limitations. Read the
relevant source and tests before editing; the context document is a snapshot.

## Repository essentials

- Backend: Java 17, Spring Boot 3.4.5, Spring Security sessions, JPA, Supabase Postgres.
- Frontend: React 19, Vite 6, JavaScript/JSX, plain CSS in `frontend/`.
- Backend packages: `src/main/java/com/it342g02/learnon/`.
- Run the backend from the root with `mvn spring-boot:run`; run the frontend
  from `frontend/` with `npm ci` and `npm run dev`.
- Run backend tests with `mvn test`, or select a relevant test class with
  `mvn -Dtest=AuthenticationFlowTest test` (see the context guide for others).
- Build the frontend with `npm run build` from `frontend/`. It replaces
  `src/main/resources/static/`; that directory is generated and ignored.
- Frontend browser tests use Playwright. No TypeScript or full typecheck is needed.
- The backend reads ignored `.env.properties` from the working directory or
  process environment variables. Never print or commit its database password.
- For real Postgres tests, run `./scripts/test-postgres.ps1`; use `-PostgresBin`
  if PostgreSQL binaries are installed elsewhere. It creates an isolated cluster.

## Supabase target

- For Supabase MCP operations in this workspace, use the **LearnOn** project:
  `adqarmjohxhpzcmtfubn` (region `ap-southeast-1`).
- Project API URL: `https://adqarmjohxhpzcmtfubn.supabase.co`.
- Organization ID: `wxyiwfgqefgnbfqrbkku`. If multiple Supabase accounts are
  connected, select the connection that lists this project; do not default to
  another account's projects. Pass this project reference explicitly to tools.
- The application also uses this project through the session pooler at
  `aws-0-ap-southeast-1.pooler.supabase.com:5432`, database `postgres`, username
  `learnon_app.adqarmjohxhpzcmtfubn`. Tables are in private schema `learnon`.
- Keep Spring's existing session authentication. Database RLS grants the backend
  role access; Spring services enforce individual user ownership/enrollment.
- See [docs/SUPABASE.md](docs/SUPABASE.md) for schema and connection operations.

## Patterns to preserve

- Controllers delegate to transactional services; services enforce the current
  database role, ownership, and enrollment rules. Keep those checks on the server.
- Learner/teacher is a user-switchable mode. Do not assume a separate admin role.
- Use `frontend/src/api.js` for JSON requests and pass CSRF tokens on mutations.
  Login uses URL-encoded form fields; module uploads use `FormData`.
- Use service view records for modules, quizzes, attempts, and progress. Quiz
  answers must remain hidden from learners until their attempt is graded.
- Course progress combines actual module completions and submitted/due quiz attempts. Read
  `ProgressService` and `QuizAttemptRepository` before changing this behavior.
- Schema changes belong in `supabase/migrations/`; Hibernate uses `ddl-auto=validate`.
  Apply migrations with a privileged connection, never the application's DML-only
  role. Explicitly grant needed access and RLS policies for new tables. Keep
  `learnon` out of exposed Data API schemas and deny `anon`/`authenticated` access.
- Keep generated files, credentials, and local environment settings out of commits.
- Update the context guide when architecture, commands, or domain behavior changes.

## User development preferences

- Before implementing HTML, CSS, or client-side JavaScript changes, read and
  follow `~/.agents/skills/modern-web-guidance/SKILL.md`, including its guidance
  retrieval workflow and any project browser-support requirements.
- Do not run a full project typecheck by default. Prefer changed-file lint and
  related tests when those tools exist. This project currently uses JavaScript.
- If TypeScript is introduced, reserve full typechecks for shared types, API
  contracts, broad changes, or an explicit request. Run the local compiler alone
  with `NODE_OPTIONS=--max-old-space-size=2048`, and report errors in touched files.
- After stopping a long-running check, confirm its Node process has exited.
