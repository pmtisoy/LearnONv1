import { useEffect, useState } from 'react';
import { request } from './api.js';

export default function NotificationsPanel({ csrf, refreshToken }) {
  const [events, setEvents] = useState([]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);
  useEffect(() => {
    let active = true;
    async function load() {
      if (document.visibilityState === 'hidden') return;
      try { const next = await request('/api/notifications'); if (active) { setEvents(next); setError(''); } }
      catch (reason) { if (active) setError(reason.message); }
    }
    load();
    const timer = window.setInterval(load, 60000);
    window.addEventListener('focus', load);
    document.addEventListener('visibilitychange', load);
    return () => { active = false; clearInterval(timer); window.removeEventListener('focus', load); document.removeEventListener('visibilitychange', load); };
  }, [refreshToken, revision]);
  async function markRead(key) {
    setBusy(true); setError('');
    try {
      await request(key ? '/api/notifications/read' : '/api/notifications/read-all', {
        method: 'PUT', csrf, headers: { 'Content-Type': 'application/json' },
        ...(key ? { body: JSON.stringify({ key }) } : {}),
      });
      setRevision(value => value + 1);
    } catch (reason) { setError(reason.message); }
    finally { setBusy(false); }
  }
  const unread = events.filter(event => !event.read).length;
  return <details className="notifications-panel">
    <summary>Notifications & reminders <span className="count-pill">{unread} unread</span></summary>
    <p>In-app deadline reminders at 24, 12, 6 and 1 hour, plus graded quiz results. Earlier reminders stay in your history.</p>
    <div className="editor-actions">
      <button type="button" className="text-button" onClick={() => setRevision(value => value + 1)}>Refresh notifications</button>
      <button type="button" className="text-button" disabled={busy || unread === 0} onClick={() => markRead()}>Mark all read</button>
    </div>
    {error && <p className="alert alert-error" role="alert">{error}</p>}
    {!events.length && !error && <p>No notifications yet.</p>}
    <ul className="notification-list">{events.map(event => <li key={event.key} className={event.read ? 'notification-read' : ''}>
      <a href={`#/courses/${event.courseId}`}><strong>{event.quizTitle}: {event.type === 'QUIZ_GRADED' ? 'results available' : `${event.hoursBefore}-hour reminder`}</strong></a>
      <span>{event.courseTitle} · {new Date(event.scheduledAt).toLocaleString()}</span>
      <span>Deadline: {new Date(event.dueAt).toLocaleString()}</span>
      {!event.read && <button type="button" className="text-button" disabled={busy} onClick={() => markRead(event.key)}>Mark read</button>}
    </li>)}</ul>
  </details>;
}
