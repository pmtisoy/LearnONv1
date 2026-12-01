import { useEffect, useRef, useState } from 'react';
import { getCsrfToken, request } from './api.js';

const answersFrom = attempt => Object.fromEntries(attempt.questions.filter(question => question.selectedChoice != null).map(question => [question.id, question.selectedChoice]));
const keyOf = answers => JSON.stringify(Object.entries(answers).sort(([a], [b]) => Number(a) - Number(b)));
const payloadFor = answers => ({ answers: Object.entries(answers).map(([questionId, selectedChoice]) => ({ questionId: Number(questionId), selectedChoice })) });

export default function QuizAttempt({ quiz, csrf, archived, onClose, onProgress }) {
  const [attempt, setAttempt] = useState(null);
  const [answers, setAnswers] = useState({});
  const [savedKey, setSavedKey] = useState(null);
  const [state, setState] = useState('loading');
  const [error, setError] = useState('');
  const [clock, setClock] = useState(Date.now());
  const [retry, setRetry] = useState(0);
  const heading = useRef(null);
  const timer = useRef(null);
  const inFlight = useRef(null);
  const submitting = useRef(false);
  const mounted = useRef(false);
  const openRequest = useRef(null);
  const latest = useRef(answers);
  latest.current = answers;
  const due = clock >= new Date(attempt?.dueAt ?? quiz.dueAt).getTime();
  const locked = archived || due || attempt?.submitted || attempt?.graded;
  const dirty = savedKey !== null && keyOf(answers) !== savedKey;
  const pending = state === 'saving' || state === 'submitting' || dirty;

  async function mutate(path, method, snapshot) {
    return request(path, { method, csrf: csrf ?? await getCsrfToken(), ...(snapshot ? { headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payloadFor(snapshot)) } : {}) });
  }
  function adopt(next) {
    const restored = answersFrom(next);
    setAttempt(next); setAnswers(restored); setSavedKey(keyOf(restored)); setState('saved');
  }

  async function openAttempt() {
    if (quiz.attempted || archived) return request(`/api/quizzes/${quiz.id}/attempt`);
    try { return await mutate(`/api/quizzes/${quiz.id}/attempt`, 'POST'); }
    catch (reason) {
      // The first POST may have succeeded even if its response never arrived.
      if (reason.status === 409) return request(`/api/quizzes/${quiz.id}/attempt`);
      throw reason;
    }
  }

  async function retryOpening() {
    setState('loading'); setError('');
    openRequest.current = openAttempt();
    try { const next = await openRequest.current; if (mounted.current) { adopt(next); onProgress(); } }
    catch (reason) { if (mounted.current) { setState('error'); setError(reason.message); } }
  }

  useEffect(() => {
    let active = true;
    mounted.current = true;
    // StrictMode may run the effect twice. Reuse the start request to avoid two POSTs.
    openRequest.current ??= openAttempt();
    openRequest.current.then(next => { if (active) { adopt(next); onProgress(); } })
      .catch(reason => { if (active) { setState('error'); setError(reason.message); } });
    return () => { active = false; mounted.current = false; clearTimeout(timer.current); };
  }, [quiz.id]);
  useEffect(() => { if (attempt) heading.current?.focus(); }, [Boolean(attempt)]);
  useEffect(() => {
    const interval = setInterval(() => setClock(Date.now()), 1000);
    return () => clearInterval(interval);
  }, []);

  // One save at a time. A response acknowledges only its snapshot, never replaces
  // edits made while the request was in flight. The next effect saves newer edits.
  useEffect(() => {
    if (!attempt || locked || submitting.current || !dirty || state === 'error' || inFlight.current) return;
    timer.current = setTimeout(() => saveSnapshot({ ...latest.current }), 500);
    return () => clearTimeout(timer.current);
  }, [answers, savedKey, locked, attempt, state, retry]);

  useEffect(() => {
    if (!pending || locked) return;
    const warn = event => { event.preventDefault(); event.returnValue = ''; };
    const stopNavigation = event => {
      const link = event.target.closest?.('a[href]');
      if (link && !link.target && !window.confirm('Your latest answers are still being saved. Leave this quiz?')) { event.preventDefault(); event.stopPropagation(); }
    };
    window.addEventListener('beforeunload', warn);
    document.addEventListener('click', stopNavigation, true);
    return () => { window.removeEventListener('beforeunload', warn); document.removeEventListener('click', stopNavigation, true); };
  }, [pending, locked]);

  async function saveSnapshot(snapshot) {
    if (inFlight.current || submitting.current || locked) return;
    setState('saving'); setError('');
    const operation = mutate(`/api/quizzes/${quiz.id}/attempt`, 'PUT', snapshot);
    inFlight.current = operation;
    try {
      const next = await operation;
      if (!mounted.current) return;
      setAttempt(next);
      setSavedKey(keyOf(answersFrom(next)));
      if (next.graded || next.submitted) {
        setAnswers(answersFrom(next));
        if (keyOf(answersFrom(next)) !== keyOf(latest.current)) setError('The attempt closed before your latest changes were saved. The recorded answers are shown.');
      }
      if (!submitting.current) setState('saved');
    } catch (reason) {
      if (mounted.current && !submitting.current) { setState('error'); setError(`Answers were not saved. ${reason.message}`); }
    } finally {
      if (inFlight.current === operation) inFlight.current = null;
    }
  }

  async function submit(event) {
    event.preventDefault();
    if (locked || submitting.current) return;
    // Capture the final answers before awaiting the previous save, then block all
    // new autosaves. The server receives exactly the user's explicit final snapshot.
    const snapshot = { ...latest.current };
    submitting.current = true;
    clearTimeout(timer.current);
    setState('submitting'); setError('');
    try {
      await inFlight.current?.catch(() => {});
      const next = await mutate(`/api/quizzes/${quiz.id}/attempt/submit`, 'POST', snapshot);
      if (!mounted.current) return;
      adopt(next); onProgress();
    } catch (reason) {
      if (mounted.current) { setState('error'); setError(`Could not confirm submission. ${reason.message} Retry Submit quiz; submitting again is safe.`); }
    } finally { submitting.current = false; }
  }

  async function refresh() {
    if (inFlight.current || submitting.current) return;
    setState('loading'); setError('');
    try { adopt(await request(`/api/quizzes/${quiz.id}/attempt`)); onProgress(); }
    catch (reason) { setState('error'); setError(reason.message); }
  }

  if (!attempt) return <div className="learning-form">{error ? <><p className="alert alert-error" role="alert">{error}</p><button type="button" className="button button-secondary small-button" onClick={retryOpening}>Retry opening quiz</button></> : <p role="status">Opening quiz…</p>}<button type="button" className="text-button" onClick={onClose}>Close</button></div>;
  return <form className="learning-form attempt-form" aria-labelledby="attempt-heading" onSubmit={submit} aria-busy={state === 'submitting'}>
    <div className="module-heading"><h4 id="attempt-heading" ref={heading} tabIndex={-1}>{attempt.title}</h4><button type="button" className="text-button" disabled={state === 'submitting' || state === 'saving' || (dirty && !locked)} onClick={onClose}>Close</button></div>
    <p className="quiz-meta">Due {new Date(attempt.dueAt).toLocaleString()}</p>
    {error && <p className="alert alert-error" role="alert">{error}</p>}
    {attempt.graded ? <p className="quiz-result" role="status">Result: {attempt.score}/{attempt.totalQuestions}. Correct answers are shown below.</p>
      : attempt.submitted ? <p className="quiz-result" role="status">Submitted. Your answers are locked. Results will be available after the deadline.</p>
      : archived ? <p className="quiz-meta">Archived course: this attempt is read only.</p>
      : due ? <p className="quiz-result" role="status">The deadline has passed. Only saved answers will be graded.</p>
      : <p className="quiz-meta">Answers save automatically. Submit quiz locks your final answers. You can submit with unanswered questions; they receive no credit.</p>}
    {due && !attempt.graded && <button type="button" className="button button-secondary small-button" disabled={state === 'loading' || state === 'saving' || state === 'submitting'} onClick={refresh}>Check results</button>}
    {attempt.questions.map((question, index) => <fieldset className="attempt-question" key={question.id} disabled={locked || state === 'submitting'}>
      <legend>{index + 1}. {question.prompt}</legend>
      {question.choices.map((choice, i) => {
        const correct = attempt.graded && question.correctChoice === i + 1;
        const wrong = attempt.graded && question.selectedChoice === i + 1 && !correct;
        return <label htmlFor={`answer-${question.id}-${i}`} className={`attempt-choice${correct ? ' choice-correct' : ''}${wrong ? ' choice-wrong' : ''}`} key={i}>
          <input id={`answer-${question.id}-${i}`} type="radio" name={`answer-${question.id}`} value={i + 1} checked={answers[question.id] === i + 1} onChange={() => { setAnswers(current => ({ ...current, [question.id]: i + 1 })); if (state === 'error') { setState('saved'); setError(''); } }} />
          <span>{choice}</span>{correct && <strong>Correct answer</strong>}{wrong && <strong>Your answer</strong>}
        </label>;
      })}
    </fieldset>)}
    {!locked && <>
      <p className="quiz-meta" role="status">{state === 'submitting' ? 'Submitting your final answers…' : state === 'saving' ? 'Saving answers…' : state === 'error' ? 'Your latest changes may not be saved.' : dirty ? 'Answer changes will save shortly.' : 'All answers saved.'}</p>
      <p className="quiz-meta">{Object.keys(answers).length} of {attempt.questions.length} questions answered.</p>
      <div className="editor-actions"><button type="submit" className="button button-primary small-button" disabled={state === 'submitting'}>{state === 'submitting' ? 'Submitting…' : 'Submit quiz'}</button>
        {state === 'error' && <button type="button" className="button button-secondary small-button" onClick={() => { setError(''); setState('saved'); setRetry(value => value + 1); }}>Retry save</button>}
        {state === 'error' && dirty && <button type="button" className="text-button" onClick={() => { if (window.confirm('Discard unsaved answer changes and close?')) onClose(); }}>Discard changes and close</button>}
      </div>
    </>}
  </form>;
}
