import { useId, useRef, useState } from 'react';
import useUnsavedChanges, { confirmUnsavedChanges } from './useUnsavedChanges.js';

const fields = course => ({ title: course?.title ?? '', description: course?.description ?? '', category: course?.category ?? '', published: course?.published ?? false });

export default function CourseDetailsForm({ course, busy, onSave, onSaved, onCancel, archiveControls, previewHref }) {
  const id = useId();
  const [draft, setDraft] = useState(() => fields(course));
  const [baseline, setBaseline] = useState(() => fields(course));
  const [state, setState] = useState('idle');
  const saving = useRef(false);
  const dirty = JSON.stringify(draft) !== JSON.stringify(baseline);
  const disabled = busy || state === 'saving' || course?.archived;
  const markClean = useUnsavedChanges(dirty && !course?.archived);
  function update(change) { setDraft(value => ({ ...value, ...change })); setState('idle'); }
  async function submit(event) {
    event.preventDefault();
    if (disabled || saving.current) return;
    saving.current = true; setState('saving');
    const payload = { ...draft, title: draft.title.trim(), description: draft.description.trim(), category: draft.category.trim() };
    try {
      const saved = await onSave(payload);
      if (saved === false) { setState('error'); return; }
      setDraft(payload); setBaseline(payload); setState('saved');
      markClean();
      onSaved?.(saved);
    } catch { setState('error'); }
    finally { saving.current = false; }
  }
  const saveStatus = state === 'saving' ? 'Saving changes…' : state === 'error' ? 'Save failed. Your edits are still here.' : dirty ? 'Unsaved changes' : state === 'saved' ? 'All changes saved' : 'No unsaved changes';
  return <form className="course-editor" aria-labelledby={`${id}-heading`} onSubmit={submit}>
    <div className="editor-toolbar">
      <div><h3 id={`${id}-heading`}>{course ? 'Course details' : 'Create a course'}</h3><p className="save-status" role="status">{course?.archived ? 'Archived · Read only' : saveStatus}</p></div>
      <div className="editor-actions">
        {previewHref && <a className="button button-secondary small-button" href={previewHref}>Learner preview</a>}
        {!course?.archived && <button type="submit" className="button button-primary small-button" disabled={disabled}>{state === 'saving' ? 'Saving…' : course ? 'Save details' : 'Create course'}</button>}
        {onCancel && <button type="button" className="button button-secondary small-button" disabled={disabled} onClick={() => { if (confirmUnsavedChanges()) onCancel(); }}>Cancel</button>}
      </div>
    </div>
    <div className="editor-grid">
      <section className="editor-card" aria-label="Catalog details">
        <h4>About this course</h4><p className="editor-hint">These details appear in the catalog and on the course page.</p>
        <div className="field"><label htmlFor={`${id}-title`}>Course title (required)</label>
          <input id={`${id}-title`} name="title" value={draft.title} onChange={event => update({ title: event.target.value })} required maxLength={150} disabled={disabled} aria-describedby={`${id}-title-count`} />
        </div>
        <p id={`${id}-title-count`} className="field-help">{draft.title.length}/150 characters</p>
        <div className="field"><label htmlFor={`${id}-description`}>Description</label>
          <textarea id={`${id}-description`} name="description" value={draft.description} onChange={event => update({ description: event.target.value })} rows={5} disabled={disabled} />
        </div>
        <div className="field"><label htmlFor={`${id}-category`}>Category (optional)</label>
          <input id={`${id}-category`} value={draft.category} maxLength={80} onChange={event => update({ category: event.target.value })} placeholder="e.g. Programming" disabled={disabled} />
        </div>
      </section>
      <aside className="editor-rail" aria-label="Course settings">
        <section className="editor-card">
          <h4>Publishing</h4><p className="editor-hint">Your selection takes effect when you save details.</p>
          <label className="checkbox-field publish-control" htmlFor={`${id}-published`}>
            <input id={`${id}-published`} name="published" type="checkbox" checked={draft.published} onChange={event => update({ published: event.target.checked })} disabled={disabled} />
            Publish so learners can enroll
          </label>
          <p className="field-help">{course?.archived ? 'Restore this course to a draft before publishing.' : 'Uncheck to save as a draft.'}</p>
        </section>
        {archiveControls}
      </aside>
    </div>
  </form>;
}
