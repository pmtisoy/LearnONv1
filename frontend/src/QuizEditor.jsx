import { useId, useRef } from 'react';
import useUnsavedChanges, { confirmUnsavedChanges } from './useUnsavedChanges.js';

export default function QuizEditor({ quizDraft, setQuizDraft, saveQuiz, updateQuestion, emptyQuestion, busy }) {
  const id = useId();
  const initial = useRef(JSON.stringify(quizDraft));
  useUnsavedChanges(initial.current !== JSON.stringify(quizDraft));
  return <form aria-labelledby={`${id}-heading`} className="learning-form quiz-editor" onSubmit={saveQuiz}>
    <h4 id={`${id}-heading`}>{quizDraft.id ? 'Edit quiz' : 'Create quiz'}</h4>
    <label className="field" htmlFor={`${id}-title`}>Quiz title (required)
      <input id={`${id}-title`} name="title" value={quizDraft.title} onChange={event => setQuizDraft({ ...quizDraft, title: event.target.value })} maxLength={150} required disabled={busy} />
    </label>
    <label className="field" htmlFor={`${id}-due`}>Due date and time (your local time, required)
      <input id={`${id}-due`} name="dueAt" type="datetime-local" value={quizDraft.dueAt} onChange={event => setQuizDraft({ ...quizDraft, dueAt: event.target.value })} required disabled={busy} />
    </label>
    <p className="quiz-meta">Populate two to six choices and select a populated correct answer. For True/False, enter just two choices. Blank choices are omitted when saved.</p>
    {quizDraft.questions.map((question, questionIndex) => <fieldset className="question-editor" key={questionIndex} disabled={busy}>
      <legend>Question {questionIndex + 1}</legend>
      <label className="field" htmlFor={`${id}-question-${questionIndex}`}>Question
        <textarea id={`${id}-question-${questionIndex}`} name={`question-${questionIndex}`} value={question.prompt} onChange={event => updateQuestion(questionIndex, { prompt: event.target.value })} required />
      </label>
      {question.choices.map((choice, choiceIndex) => <div className="choice-editor" key={choiceIndex}>
        <input id={`${id}-correct-${questionIndex}-${choiceIndex}`} type="radio" name={`${id}-correct-${questionIndex}`} checked={question.correctChoice === choiceIndex + 1} onChange={() => updateQuestion(questionIndex, { correctChoice: choiceIndex + 1 })} aria-label={`Question ${questionIndex + 1}: choice ${choiceIndex + 1} is correct`} />
        <label htmlFor={`${id}-choice-${questionIndex}-${choiceIndex}`}>Choice {choiceIndex + 1}</label>
        <input id={`${id}-choice-${questionIndex}-${choiceIndex}`} name={`choice-${questionIndex}-${choiceIndex}`} value={choice} onChange={event => {
          const choices = [...question.choices]; choices[choiceIndex] = event.target.value; updateQuestion(questionIndex, { choices });
        }} maxLength={500} />
      </div>)}
      <button type="button" className="text-button" disabled={question.choices.length >= 6} onClick={() => updateQuestion(questionIndex, { choices: [...question.choices, ''] })}>+ Add another choice</button>
      {quizDraft.questions.length > 1 && <button type="button" className="text-button danger-text" onClick={() => setQuizDraft({ ...quizDraft, questions: quizDraft.questions.filter((_, index) => index !== questionIndex) })}>Remove question {questionIndex + 1}</button>}
    </fieldset>)}
    <button type="button" className="button button-secondary small-button" disabled={busy} onClick={() => setQuizDraft({ ...quizDraft, questions: [...quizDraft.questions, emptyQuestion()] })}>+ Add question</button>
    <div className="editor-actions">
      <button type="submit" className="button button-primary small-button" disabled={busy}>{busy ? 'Saving quiz…' : quizDraft.id ? 'Save quiz' : 'Create quiz'}</button>
      <button type="button" className="button button-secondary small-button" disabled={busy} onClick={() => { if (confirmUnsavedChanges()) setQuizDraft(null); }}>Cancel</button>
    </div>
  </form>;
}
