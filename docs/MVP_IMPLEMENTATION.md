# School demonstration MVP

Goal: deliver a complete teacher-to-learner demonstration using the existing React, Spring sessions and private Supabase Postgres schema.

Architecture: additive schema migration, transactional ownership/enrollment checks, service DTOs, native accessible React controls. Preserve existing records. No frontend framework migration. Work on `feat/mvp-learning-flow`.

## Shared API contract

- Course adds `archived` boolean. `PUT /api/courses/{id}/archive` accepts `{archived: true|false}`. Archiving unpublishes; restore leaves draft. Existing enrolled learners can read archived content, but cannot mutate learning activity. Catalog excludes archives.
- Module view adds `position` and `completed`. `PUT /api/modules/{id}/completion` accepts `{completed: boolean}` and returns ProgressView. Enrolled learners only. `PUT /api/courses/{id}/modules/order` accepts `{moduleIds: [...]}` (complete permutation) and returns module views. Teachers use accessible up/down controls.
- ProgressView retains existing fields, but completedLessons/totalLessons derive from module completion. Adds nullable `nextModuleId`, `nextModuleTitle`. Manual progress writes return 410. Completed quizzes include submitted attempts and attempts whose deadlines elapsed.
- `POST /api/quizzes/{id}/attempt/submit` accepts `{answers:[{questionId,selectedChoice}]}`. Saves final snapshot atomically, sets submittedAt, prevents later edits, and is idempotent. Existing autosave stays PUT. AttemptView and QuizSummary add `submitted`, `submittedAt`, `status` (`NOT_STARTED`, `IN_PROGRESS`, `SUBMITTED`, `GRADED`, `MISSED`). Answers/scores remain hidden until deadline grading.
- `GET /api/courses/{id}/results` owner only returns `{courseId,quizzes:[{id,title,dueAt,questionCount}],learners:[{userId,firstName,lastName,email,completedLessons,totalLessons,completionPercentage,quizResults:[{quizId,status,score,totalQuestions,submittedAt}]}]}`.
- Shared backend CourseService helpers: `requireActive(Course)` throws 409 for archived courses; `requireActiveTeacherOwnedCourse(Long,String)` validates owner and active status.

## Tasks and verification

- [x] Backend module completion, ordering, automatic progress, archive and migration (main agent).
- [x] Quiz submission, answer reconciliation, teacher results and focused tests (backend worker; quiz-related files only).
- [x] Dedicated course editor, learner preview, continue learning, results, submission, feedback and frontend splitting (frontend worker; frontend only).
- [x] Opt-in idempotent demo seed and demonstration guide.
- [x] Run meaningful backend H2 and isolated Postgres tests, frontend build and browser flows.
- [x] Apply verified additive migration to LearnOn; restart API and retain running frontend.
- [x] Review integration and update context documentation.

Constraints: no full TypeScript check; no credentials in source/logs; no unrelated production data reset. Native forms/tables and existing CSS are appropriate to the existing project. User approved implementation, so no additional design approval gate.

## Final verification

- Backend: 34 tests passed across H2 and isolated PostgreSQL (retained Surefire reports).
- Frontend: production build passed; all 10 Playwright tests passed on 2026-12-02. Browser flows use mocked API responses; backend integration tests verify persistence separately.
- Live startup: Hibernate validated the configured Supabase schema; frontend, API root, and proxied CSRF endpoint responded successfully. Unauthenticated session lookup returns 401.
- Reviewed quiz submission/retry handling, teacher results ownership, archive controls, editor forms, and mobile results screenshot.
- Demo seeding remains opt-in; the hosted database was not seeded during final verification.
- Remaining scope limits: no pagination; checkpoint scores remain hidden until the deadline.
