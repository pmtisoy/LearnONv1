import { useEffect, useState } from 'react';
import QuizAnalytics from './QuizAnalytics.jsx';
import { request } from './api.js';

export const statusLabel = status => ({ NOT_STARTED: 'Not started', IN_PROGRESS: 'In progress', SUBMITTED: 'Submitted · awaiting grading', GRADED: 'Graded', MISSED: 'Missed' }[status] ?? 'Not started');

export default function CourseResults({ course, mutate, onChange }) {
  const [results, setResults] = useState(null);
  const [enrollments, setEnrollments] = useState([]);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);
  useEffect(() => {
    let active = true;
    setBusy(true);
    Promise.all([request(`/api/courses/${course.id}/results`), request(`/api/enrollments/course/${course.id}`)])
      .then(([next, roster]) => { if (active) { setResults(next); setEnrollments(roster); setError(''); } })
      .catch(reason => { if (active) setError(reason.message); })
      .finally(() => { if (active) setBusy(false); });
    return () => { active = false; };
  }, [course.id, revision]);

  async function changeRoster(action, message) {
    if (busy) return;
    setBusy(true); setError(''); setNotice('');
    try { await action(); setNotice(message); setRevision(value => value + 1); onChange?.(); }
    catch (reason) { setError(reason.message); setBusy(false); }
  }

  return <section className="results-panel" aria-busy={busy}>
    <div className="section-heading"><h3>Results & learners</h3><button type="button" className="text-button" disabled={busy} onClick={() => setRevision(value => value + 1)}>Refresh results</button></div>
    <p>Scores and correct answers become available after each quiz deadline.</p>
    {error && <p className="alert alert-error" role="alert">{error}</p>}
    {notice && <p className="alert alert-success" role="status">{notice}</p>}
    {!results && !error && <p role="status">Loading results…</p>}
    {results && <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="results-caption">
      <table className="results-table">
        <caption id="results-caption">Learner progress and quiz results</caption>
        <thead><tr><th scope="col">Learner</th><th scope="col">Lessons</th><th scope="col">Overall progress</th>{results.quizzes.map(quiz => <th scope="col" key={quiz.id}>{quiz.title}<small>Due {new Date(quiz.dueAt).toLocaleString()}</small></th>)}{!course.archived && <th scope="col">Enrollment</th>}</tr></thead>
        <tbody>{results.learners.map(learner => <tr key={learner.userId}>
          <th scope="row">{learner.firstName} {learner.lastName}<small>{learner.email}</small></th>
          <td>{learner.completedLessons}/{learner.totalLessons}</td>
          <td>{Math.round(learner.completionPercentage ?? 0)}%</td>
          {results.quizzes.map(quiz => {
            const result = learner.quizResults.find(entry => entry.quizId === quiz.id);
            return <td key={quiz.id}>{statusLabel(result?.status)}{result?.status === 'GRADED' && result.score != null && <strong className="result-score">{result.score}/{result.totalQuestions}</strong>}{result?.submittedAt && <small>Submitted {new Date(result.submittedAt).toLocaleString()}</small>}</td>;
          })}
          {!course.archived && <td><button type="button" className="text-button danger-text" disabled={busy || !enrollments.some(entry => entry.user.id === learner.userId)} aria-label={`Remove ${learner.firstName} ${learner.lastName}`} onClick={() => {
            if (!window.confirm(`Remove ${learner.firstName} from this course? Their lesson progress will be removed.`)) return;
            const enrollment = enrollments.find(entry => entry.user.id === learner.userId);
            changeRoster(() => mutate(`/api/enrollments/${enrollment.id}`, { method: 'DELETE' }), 'Learner removed.');
          }}>Remove</button></td>}
        </tr>)}</tbody>
      </table>
      {results.learners.length === 0 && <p className="empty-state">No learners enrolled yet. Add a learner below or publish the course for self-enrollment.</p>}
    </div>}
    {results && <QuizAnalytics key={course.id} quizzes={results.quizzes} revision={revision} />}
    {!course.archived && <form className="add-learner-form" aria-label="Add learner" onSubmit={event => {
      event.preventDefault();
      const form = event.currentTarget;
      const email = new FormData(form).get('email').trim();
      changeRoster(async () => { await mutate(`/api/courses/${course.id}/learners?email=${encodeURIComponent(email)}`, { method: 'POST' }); form.reset(); }, 'Learner added.');
    }}>
      <label className="field" htmlFor="learner-email">Add existing learner by email (required)<input id="learner-email" type="email" name="email" autoCapitalize="none" spellCheck={false} required disabled={busy} /></label>
      <button type="submit" className="button button-secondary small-button" disabled={busy}>Add learner</button>
    </form>}
  </section>;
}
