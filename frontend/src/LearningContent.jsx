import { useCallback, useEffect, useRef, useState } from "react";
import { getCsrfToken, request } from "./api.js";
import { confirmUnsavedChanges } from "./useUnsavedChanges.js";
import ModuleEditor from "./ModuleEditor.jsx";
import QuizEditor from "./QuizEditor.jsx";
import QuizAttempt from "./QuizAttempt.jsx";
import { statusLabel } from "./CourseResults.jsx";

const emptyQuestion = () => ({ prompt: "", choices: ["", "", "", ""], correctChoice: 1 });
function localDateTime(value) {
  const date = value ? new Date(value) : new Date(Date.now() + 3600000);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
}

export default function LearningContent({ courseId, role, csrf, onQuizProgressChange, archived = false, preview = false }) {
  const [modules, setModules] = useState([]);
  const [quizzes, setQuizzes] = useState([]);
  const [moduleDraft, setModuleDraft] = useState(null);
  const [quizDraft, setQuizDraft] = useState(null);
  const [activeQuiz, setActiveQuiz] = useState(null);
  const [previewQuiz, setPreviewQuiz] = useState(null);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const trigger = useRef(null);
  const editor = useRef(null);
  const canEdit = role === "TEACHER" && !archived && !preview;
  const canComplete = role === "LEARNER" && !archived && !preview;

  const loadContent = useCallback(async () => {
    const [nextModules, nextQuizzes] = await Promise.all([
      request(`/api/courses/${courseId}/modules`), request(`/api/courses/${courseId}/quizzes`),
    ]);
    setModules(nextModules); setQuizzes(nextQuizzes);
  }, [courseId]);
  useEffect(() => {
    let active = true;
    Promise.all([request(`/api/courses/${courseId}/modules`), request(`/api/courses/${courseId}/quizzes`)])
      .then(([nextModules, nextQuizzes]) => { if (active) { setModules(nextModules); setQuizzes(nextQuizzes); } })
      .catch(reason => { if (active) setError(reason.message); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [courseId]);
  useEffect(() => { if (moduleDraft || quizDraft) editor.current?.querySelector('input')?.focus(); }, [Boolean(moduleDraft), Boolean(quizDraft)]);
  useEffect(() => {
    const next = quizzes.map(quiz => new Date(quiz.dueAt).getTime()).filter(time => time > Date.now()).sort((a, b) => a - b)[0];
    if (!next) return;
    const timer = setTimeout(() => { loadContent().catch(reason => setError(reason.message)); onQuizProgressChange?.(); }, Math.min(next - Date.now() + 100, 2147483647));
    return () => clearTimeout(timer);
  }, [quizzes, loadContent, onQuizProgressChange]);

  async function mutate(path, options) { return request(path, { ...options, csrf: csrf ?? await getCsrfToken() }); }
  async function perform(action, message = "Changes saved.") {
    if (busy) return;
    setBusy(true); setError(""); setNotice("");
    try { await action(); await loadContent(); setNotice(message); onQuizProgressChange?.(); }
    catch (reason) { setError(reason.message); }
    finally { setBusy(false); }
  }
  function startModuleDraft(module = null) {
    setModuleDraft(module
      ? {
          id: module.id,
          title: module.title,
          type: module.type,
          content: module.content ?? "",
          fileName: module.fileName,
        }
      : { id: null, title: "", type: "TEXT", content: "", fileName: null });
  }

  async function saveModule(event) {
    event.preventDefault();
    const form = event.currentTarget;
    const formData = new FormData();
    formData.set("title", moduleDraft.title);
    formData.set("type", moduleDraft.type);
    if (moduleDraft.type !== "PDF") {
      formData.set("content", moduleDraft.content);
    }
    const fileInput = form.querySelector('input[name="file"]');
    const file = fileInput?.files?.[0];
    if (file) {
      formData.set("file", file);
    }
    const endpoint = moduleDraft.id
      ? `/api/modules/${moduleDraft.id}`
      : `/api/courses/${courseId}/modules`;

    await perform(async () => {
      await mutate(endpoint, {
        method: moduleDraft.id ? "PUT" : "POST",
        body: formData,
      });
      setModuleDraft(null);
    });
  }

  function startQuizDraft(quiz = null) {
    if (!quiz) {
      setQuizDraft({
        id: null,
        title: "",
        dueAt: localDateTime(null),
        questions: [emptyQuestion()],
      });
      return;
    }
    setBusy(true);
    request(`/api/quizzes/${quiz.id}`)
      .then((detail) => setQuizDraft({
        id: detail.id,
        title: detail.title,
        dueAt: localDateTime(detail.dueAt),
        questions: detail.questions.map((question) => ({
          prompt: question.prompt,
          choices: question.choices,
          correctChoice: question.correctChoice,
        })),
      }))
      .catch((loadError) => setError(loadError.message || "Could not load this quiz."))
      .finally(() => setBusy(false));
  }

  function updateQuestion(index, update) {
    setQuizDraft((current) => ({
      ...current,
      questions: current.questions.map((question, questionIndex) =>
        questionIndex === index ? { ...question, ...update } : question),
    }));
  }

  async function saveQuiz(event) {
    event.preventDefault();
    const payload = {
      title: quizDraft.title,
      dueAt: new Date(quizDraft.dueAt).toISOString(),
      questions: quizDraft.questions,
    };
    await perform(async () => {
      await mutate(
        quizDraft.id ? `/api/quizzes/${quizDraft.id}` : `/api/courses/${courseId}/quizzes`,
        {
          method: quizDraft.id ? "PUT" : "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(payload),
        },
      );
      setQuizDraft(null);
      onQuizProgressChange?.();
    });
  }

  async function deleteQuiz(quizId) {
    await perform(async () => {
      await mutate(`/api/quizzes/${quizId}`, { method: "DELETE" });
      onQuizProgressChange?.();
    });
  }


  async function moveModule(index, direction) {
    const ordered = [...modules];
    [ordered[index], ordered[index + direction]] = [ordered[index + direction], ordered[index]];
    const moved = modules[index];
    await perform(async () => {
      await mutate(`/api/courses/${courseId}/modules/order`, { method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ moduleIds: ordered.map(module => module.id) }) });
    }, `${moved.title} moved to position ${index + direction + 1}.`);
    requestAnimationFrame(() => document.getElementById(`module-title-${moved.id}`)?.focus());
  }

  if (loading) return <p role="status">Loading lessons and quizzes…</p>;
  return <section className={`learning-content${role === "LEARNER" ? " learner-content" : ""}`} aria-busy={busy}>
    {canEdit && <div className="content-toolbar"><div><strong>Course content</strong><p>{modules.length} {modules.length === 1 ? 'module' : 'modules'} · {quizzes.length} {quizzes.length === 1 ? 'quiz' : 'quizzes'}</p></div><a className="button button-secondary small-button" href={`#/teacher/courses/${courseId}/preview`}>Learner preview</a></div>}
    {error && <div><p className="alert alert-error" role="alert">{error}</p><button type="button" className="text-button" disabled={busy} onClick={() => perform(async () => {}, "Content refreshed.")}>Reload content</button></div>}
    {notice && <p className="alert alert-success" role="status">{notice}</p>}
    <div className="learning-block">
      <div className="learning-block-heading"><h3>{role === "LEARNER" ? "Lessons" : "Modules"}</h3>{canEdit && <button type="button" className="text-button" disabled={busy} onClick={() => { if (!confirmUnsavedChanges()) return; setQuizDraft(null); startModuleDraft(); }}>+ Add module</button>}</div>
      {modules.length === 0 && <div className="learning-empty"><span className="empty-icon" aria-hidden="true">+</span><strong>No lessons yet</strong><p>{canEdit ? 'Add a text lesson, a web or video link, or a PDF to begin your course.' : 'Your teacher has not added lessons yet.'}</p>{canEdit && !moduleDraft && <button type="button" className="button button-secondary small-button" onClick={() => { if (!confirmUnsavedChanges()) return; setQuizDraft(null); startModuleDraft(); }}>Add your first module</button>}</div>}
      <ol className="module-list">{modules.map((module, index) => <li key={module.id}>
        <details className="module-item learner-lesson" id={`module-${module.id}`} open={role === "TEACHER" ? true : undefined}>
          <summary id={`module-title-${module.id}`}>{module.title}{module.completed && !preview && <span className="status-pill">Completed</span>}</summary>
          {module.type === "TEXT" && <p className="module-text">{module.content}</p>}
          {module.type === "LINK" && <a href={module.content} target="_blank" rel="noreferrer">Open learning link (new tab)</a>}
          {module.type === "PDF" && <a href={`/api/modules/${module.id}/file`} target="_blank" rel="noreferrer">View {module.fileName} (new tab)</a>}
          {canComplete && <button type="button" className="button button-secondary small-button" disabled={busy} aria-label={module.completed ? `Mark ${module.title} incomplete` : `Mark ${module.title} complete`} onClick={() => perform(async () => {
            await mutate(`/api/modules/${module.id}/completion`, { method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ completed: !module.completed }) });
          }, module.completed ? "Lesson marked incomplete." : "Lesson completed.")}>{module.completed ? "Mark incomplete" : "Mark complete"}</button>}
          {canEdit && <div className="editor-actions">
            <button type="button" className="text-button" disabled={busy || index === 0} aria-label={`Move ${module.title} up`} onClick={() => moveModule(index, -1)}>↑ Up</button>
            <button type="button" className="text-button" disabled={busy || index === modules.length - 1} aria-label={`Move ${module.title} down`} onClick={() => moveModule(index, 1)}>↓ Down</button>
            <button type="button" className="text-button" disabled={busy} aria-label={`Edit ${module.title}`} onClick={() => { if (!confirmUnsavedChanges()) return; setQuizDraft(null); startModuleDraft(module); }}>Edit</button>
            <button type="button" className="text-button danger-text" disabled={busy} aria-label={`Delete ${module.title}`} onClick={() => {
              if (window.confirm(`Delete ${module.title}? This also removes its completion records.`)) perform(() => mutate(`/api/modules/${module.id}`, { method: "DELETE" }), "Module deleted.");
            }}>Delete</button>
          </div>}
        </details>
      </li>)}</ol>
      {canEdit && moduleDraft && <div ref={editor}><ModuleEditor key={moduleDraft.id ?? "new"} {...{ moduleDraft, setModuleDraft, saveModule, busy }} /></div>}
    </div>
    <div className="learning-block">
      <div className="learning-block-heading"><h3>Quizzes</h3>{canEdit && <button type="button" className="text-button" disabled={busy} onClick={() => { if (!confirmUnsavedChanges()) return; setModuleDraft(null); startQuizDraft(); }}>+ Create quiz</button>}</div>
      {quizzes.length === 0 && <div className="learning-empty"><span className="empty-icon" aria-hidden="true">?</span><strong>No quizzes yet</strong><p>{canEdit ? 'Create a quiz to check understanding. Results and correct answers appear after the deadline.' : 'Your teacher has not added a quiz yet.'}</p>{canEdit && !quizDraft && <button type="button" className="button button-secondary small-button" onClick={() => { if (!confirmUnsavedChanges()) return; setModuleDraft(null); startQuizDraft(); }}>Create your first quiz</button>}</div>}
      {quizzes.map(quiz => <article className="quiz-item" key={quiz.id}>
        <div><h4>{quiz.title}</h4><p className="quiz-meta">{quiz.questionCount} questions · Due {new Date(quiz.dueAt).toLocaleString()}</p>
          {!preview && role === "LEARNER" && <p className="quiz-meta">{statusLabel(quiz.status || (quiz.graded ? 'GRADED' : quiz.attempted ? 'IN_PROGRESS' : Date.now() >= new Date(quiz.dueAt).getTime() ? 'MISSED' : 'NOT_STARTED'))}</p>}
        </div>
        {canEdit ? <div className="course-actions">
          <button type="button" className="text-button" disabled={busy} aria-label={`Edit ${quiz.title}`} onClick={() => { if (!confirmUnsavedChanges()) return; setModuleDraft(null); startQuizDraft(quiz); }}>Edit</button>
          <button type="button" className="text-button danger-text" disabled={busy} aria-label={`Delete ${quiz.title}`} onClick={() => { if (window.confirm(`Delete ${quiz.title}?`)) deleteQuiz(quiz.id); }}>Delete</button>
        </div> : preview ? <button type="button" className="text-button" disabled={busy} onClick={() => perform(async () => { setPreviewQuiz(await request(`/api/quizzes/${quiz.id}`)); }, "Quiz preview opened.")}>Preview questions</button> : role === "LEARNER" && <div className="quiz-learner-actions">
          {quiz.graded && <strong>Score: {quiz.score}/{quiz.totalQuestions}</strong>}
          <button type="button" className="button button-secondary small-button" disabled={busy || Boolean(activeQuiz) || (!quiz.attempted && (archived || Date.now() >= new Date(quiz.dueAt).getTime()))} onClick={event => { trigger.current = event.currentTarget; setActiveQuiz(quiz); }}>{quiz.attempted ? "View attempt" : archived ? "Read only" : Date.now() >= new Date(quiz.dueAt).getTime() ? "Closed" : "Start quiz"}</button>
        </div>}
      </article>)}
      {canEdit && quizDraft && <div ref={editor}><QuizEditor key={quizDraft.id ?? "new"} {...{ quizDraft, setQuizDraft, saveQuiz, updateQuestion, emptyQuestion, busy }} /></div>}
      {activeQuiz && <QuizAttempt key={activeQuiz.id} quiz={activeQuiz} csrf={csrf} archived={archived} onProgress={() => { loadContent().catch(reason => setError(reason.message)); onQuizProgressChange?.(); }} onClose={() => { setActiveQuiz(null); requestAnimationFrame(() => trigger.current?.focus()); }} />}
      {previewQuiz && <section className="learning-form"><h4>{previewQuiz.title}</h4><p>Preview only. Learners answer these questions in their own attempt.</p>{previewQuiz.questions.map((question, index) => <fieldset className="attempt-question" disabled key={question.id ?? index}><legend>{index + 1}. {question.prompt}</legend>{question.choices.map((choice, i) => <label className="attempt-choice" key={i}><input type="radio" name={`preview-${index}`} />{choice}</label>)}</fieldset>)}<button type="button" className="text-button" onClick={() => setPreviewQuiz(null)}>Close preview</button></section>}
    </div>
  </section>;
}
