import { useId } from 'react';

export default function ModuleEditor({ moduleDraft, setModuleDraft, saveModule, busy }) {
  const id = useId();
  return <form aria-labelledby={`${id}-heading`} className="learning-form" onSubmit={saveModule}>
    <h4 id={`${id}-heading`}>{moduleDraft.id ? 'Edit module' : 'Add module'}</h4>
    <label className="field" htmlFor={`${id}-title`}>Lesson title (required)
      <input id={`${id}-title`} name="title" value={moduleDraft.title} onChange={event => setModuleDraft({ ...moduleDraft, title: event.target.value })} required maxLength={150} disabled={busy} />
    </label>
    <label className="field" htmlFor={`${id}-type`}>Content type
      <select id={`${id}-type`} name="type" value={moduleDraft.type} onChange={event => setModuleDraft({ ...moduleDraft, type: event.target.value, content: '' })} disabled={busy}>
        <option value="TEXT">Plain text</option><option value="LINK">Web or video link</option><option value="PDF">PDF upload</option>
      </select>
    </label>
    {moduleDraft.type === 'PDF' ? <label className="field" htmlFor={`${id}-file`}>PDF file (maximum 20 MB){moduleDraft.fileName ? ` — current: ${moduleDraft.fileName}` : ' (required)'}
      <input id={`${id}-file`} name="file" type="file" accept="application/pdf,.pdf" required={!moduleDraft.fileName} disabled={busy} />
    </label> : moduleDraft.type === 'LINK' ? <label className="field" htmlFor={`${id}-content`}>Web or video address (required)
      <input id={`${id}-content`} name="content" type="url" value={moduleDraft.content} onChange={event => setModuleDraft({ ...moduleDraft, content: event.target.value })} placeholder="https://example.com/lesson" required disabled={busy} />
    </label> : <label className="field" htmlFor={`${id}-content`}>Lesson text (required)
      <textarea id={`${id}-content`} name="content" rows={4} value={moduleDraft.content} onChange={event => setModuleDraft({ ...moduleDraft, content: event.target.value })} required disabled={busy} />
    </label>}
    {moduleDraft.type === "LINK" && <p className="quiz-meta">Video lessons use external links only. Videos open on the provider’s website; embedding and video uploads are unavailable.</p>}
    <div className="editor-actions">
      <button type="submit" className="button button-primary small-button" disabled={busy}>{busy ? 'Saving module…' : moduleDraft.id ? 'Save module' : 'Add module'}</button>
      <button type="button" className="button button-secondary small-button" disabled={busy} onClick={() => setModuleDraft(null)}>Cancel</button>
    </div>
  </form>;
}
