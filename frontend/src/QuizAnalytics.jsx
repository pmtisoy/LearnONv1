import { useEffect, useState } from 'react';
import { request } from './api.js';

export default function QuizAnalytics({ quizzes, revision }) {
  const [quizId, setQuizId] = useState('');
  const [data, setData] = useState(null);
  const [error, setError] = useState('');
  useEffect(() => {
    let active = true;
    setData(null); setError('');
    if (quizId) request(`/api/quizzes/${quizId}/analytics`).then(next => { if (active) setData(next); }).catch(reason => { if (active) setError(reason.message); });
    return () => { active = false; };
  }, [quizId, revision]);
  return <section className="quiz-analytics">
    <h4>Question analytics</h4>
    <p>Available after the quiz deadline. Percentages include all graded attempts, including unfinished attempts automatically graded at the deadline. Learners who never started are excluded.</p>
    <label className="field">Quiz<select value={quizId} onChange={e => setQuizId(e.target.value)}><option value="">Select a quiz</option>{quizzes.map(quiz => <option key={quiz.id} value={quiz.id} disabled={Date.now() < Date.parse(quiz.dueAt)}>{quiz.title}{Date.now() < Date.parse(quiz.dueAt) ? ' (before deadline)' : ''}</option>)}</select></label>
    {error && <p className="alert alert-error" role="alert">{error}</p>}
    {quizId && !data && !error && <p role="status">Loading analytics.</p>}
    {data && <><p>{data.gradedAttempts} graded attempts · {data.submittedAttempts} submitted</p>{data.questions.map((question, i) => <article key={question.questionId} className="question-editor">
      <h5>{i + 1}. {question.prompt}</h5>
      <p>Correct: {question.correct} ({Math.round(question.correctPercentage)}%) · Incorrect: {question.incorrect} · Unanswered: {question.unanswered}</p>
      <ul>{question.choices.map(choice => <li key={choice.choice}>{choice.text}{choice.correct ? ' (correct answer)' : ''}: {choice.count} selected</li>)}</ul>
    </article>)}</>}
  </section>;
}
