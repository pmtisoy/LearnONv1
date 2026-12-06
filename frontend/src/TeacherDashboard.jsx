import { useEffect, useRef, useState } from 'react';
import { getCsrfToken, request } from './api.js';
import { confirmUnsavedChanges } from './useUnsavedChanges.js';
import CourseDetailsForm from './CourseDetailsForm.jsx';
import CourseResults from './CourseResults.jsx';
import LearningContent from './LearningContent.jsx';

const sectionFromHash = () => window.location.hash.split('/')[4] || 'details';

export default function TeacherDashboard({ dashboard, selectedCourseId, csrf, onQuizProgressChange }) {
  const [creating, setCreating] = useState(false);
  const [section, setSection] = useState(sectionFromHash);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [showArchived, setShowArchived] = useState(false);
  const heading = useRef(null);
  const courses = dashboard?.courses ?? [];
  const course = courses.find(entry => entry.id === selectedCourseId);

  useEffect(() => {
    const sync = () => { setSection(sectionFromHash()); setError(''); setNotice(''); };
    window.addEventListener('hashchange', sync);
    return () => window.removeEventListener('hashchange', sync);
  }, []);
  useEffect(() => { heading.current?.focus(); document.title = `${course?.title ?? 'Teacher studio'} | LearnOn`; }, [selectedCourseId, section, course?.title]);

  async function mutate(path, options) { return request(path, { ...options, csrf: csrf ?? await getCsrfToken() }); }
  async function perform(action, message = '') {
    if (busy) return false;
    setBusy(true); setError(''); setNotice('');
    try { const result = await action(); setNotice(message); onQuizProgressChange(); return result ?? true; }
    catch (reason) { setError(reason.message); return false; }
    finally { setBusy(false); }
  }
  const feedback = <>{error && <p className="alert alert-error" role="alert">{error}</p>}{notice && <p className="alert alert-success" role="status">{notice}</p>}</>;

  if (selectedCourseId !== null) {
    if (!course) return <section><a className="back-link" href="#">← Back to courses</a><p className="empty-state">This course is unavailable.</p></section>;
    return <section className="teacher-editor">
      <a className="back-link" href="#">← Back to courses</a>
      <header className="learner-course-heading"><h2 tabIndex={-1} ref={heading}>{course.title}</h2><span className="status-pill">{course.archived ? 'Archived' : course.published ? 'Published' : 'Draft'}</span></header>
      {course.archived && <p className="alert" role="status">This course is archived and read only. Restore it to a draft to edit or publish again.</p>}
      <nav className="course-navigation" aria-label="Course editor">{['details', 'content', 'results', 'preview'].map(item => <a key={item} href={`#/teacher/courses/${course.id}/${item}`} aria-current={section === item ? 'page' : undefined}>{item === 'preview' ? 'Learner preview' : item.charAt(0).toUpperCase() + item.slice(1)}</a>)}</nav>
      {feedback}
      {section === 'details' && <CourseDetailsForm key={`${course.id}-${course.archived}`} course={course} busy={busy}
        previewHref={`#/teacher/courses/${course.id}/preview`}
        onSave={payload => perform(() => mutate(`/api/courses/${course.id}`, { method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload) }))}
        archiveControls={<section className="editor-card archive-panel">
          <h4>{course.archived ? 'Restore course' : 'Archive course'}</h4>
          <p>{course.archived ? 'Restoring keeps this course unpublished until you publish it.' : 'Archive to remove this course from the catalog. Enrolled learners keep read-only access.'}</p>
          <button type="button" className="button button-secondary small-button danger-text" disabled={busy} onClick={() => {
            if (!confirmUnsavedChanges()) return;
            if (!course.archived && !window.confirm('Archive this course? Learners will have read-only access.')) return;
            perform(() => mutate(`/api/courses/${course.id}/archive`, { method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ archived: !course.archived }) }), course.archived ? 'Course restored as a draft.' : 'Course archived.');
          }}>{course.archived ? 'Restore course' : 'Archive course'}</button>
        </section>} />}
      {section === 'content' && <LearningContent key={`${course.id}-editor-${course.archived}`} courseId={course.id} role="TEACHER" archived={course.archived} csrf={csrf} onQuizProgressChange={onQuizProgressChange} />}
      {section === 'results' && <CourseResults key={course.id} course={course} mutate={mutate} onChange={onQuizProgressChange} />}
      {section === 'preview' && <><p className="alert">Learner preview — completion and quiz submissions are disabled. Correct answers are hidden.</p><header className="learner-course-heading"><h3>{course.title}</h3><p>{course.description}</p></header><LearningContent key={`${course.id}-preview`} courseId={course.id} role="LEARNER" preview csrf={csrf} archived={course.archived} /></>}
    </section>;
  }

  return <section className="teacher-studio">
    <div className="section-heading"><h3>Your courses</h3><button type="button" className="button button-primary small-button" onClick={() => setCreating(true)} disabled={creating}>+ Add course</button></div>
    {feedback}
    {creating && <CourseDetailsForm busy={busy} onCancel={() => setCreating(false)}
      onSave={payload => perform(() => mutate('/api/courses', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload) }), 'Course created. Add lessons and quizzes next.')}
      onSaved={created => { setCreating(false); window.location.hash = `/teacher/courses/${created.id}/content`; }} />}
    <label className="checkbox-field archive-filter"><input type="checkbox" checked={showArchived} onChange={event => setShowArchived(event.target.checked)} /> Show archived courses</label>
    <div className="teacher-course-list">{courses.filter(entry => showArchived || !entry.archived).map(entry => <article className="teacher-course-card" key={entry.id}>
      <div className="teacher-course-heading"><div><span className="status-pill">{entry.archived ? 'Archived' : entry.published ? 'Published' : 'Draft'}</span><h4>{entry.title}</h4><p>{entry.description || 'No description added.'}</p></div><a className="button button-secondary small-button" href={`#/teacher/courses/${entry.id}/details`}>Open course<span className="visually-hidden">: {entry.title}</span></a></div>
    </article>)}</div>
    {courses.filter(entry => showArchived || !entry.archived).length === 0 && <p className="empty-state">No {showArchived ? '' : 'active '}courses yet. Create a course to start your learning community.</p>}
  </section>;
}
