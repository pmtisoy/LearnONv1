import { useId, useState } from 'react';

export default function CourseDetailsForm({ course, busy, onSave, onCancel }) {
  const id = useId();
  const [draft, setDraft] = useState({ title: '', description: '', published: false, ...course });
  return (
    <form className="course-editor" aria-labelledby={`${id}-heading`} onSubmit={event => { event.preventDefault(); onSave({ title: draft.title.trim(), description: draft.description.trim(), category: (draft.category ?? '').trim(), published: draft.published }); }}>
      <h3 id={`${id}-heading`}>{course ? 'Course details' : 'Create a course'}</h3>
      <label className="field" htmlFor={`${id}-title`}>Course title (required)
        <input id={`${id}-title`} name="title" value={draft.title} onChange={event => setDraft({ ...draft, title: event.target.value })} required maxLength={150} disabled={busy || course?.archived} />
      </label>
      <label className="field" htmlFor={`${id}-description`}>Description
        <textarea id={`${id}-description`} name="description" value={draft.description ?? ''} onChange={event => setDraft({ ...draft, description: event.target.value })} rows={4} disabled={busy || course?.archived} />
      </label>
      <label className="field" htmlFor={`${id}-category`}>Category (optional)
        <input id={`${id}-category`} value={draft.category ?? ''} maxLength={80} onChange={event => setDraft({ ...draft, category: event.target.value })} disabled={busy || course?.archived} />
      </label>
      <label className="checkbox-field" htmlFor={`${id}-published`}>
        <input id={`${id}-published`} name="published" type="checkbox" checked={draft.published} onChange={event => setDraft({ ...draft, published: event.target.checked })} disabled={busy || course?.archived} />
        Publish so learners can enroll
      </label>
      {!course?.archived && <div className="editor-actions">
        <button type="submit" className="button button-primary small-button" disabled={busy}>{busy ? 'Saving…' : course ? 'Save details' : 'Create course'}</button>
        {onCancel && <button type="button" className="button button-secondary small-button" disabled={busy} onClick={onCancel}>Cancel</button>}
      </div>}
    </form>
  );
}
