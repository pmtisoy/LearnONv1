import { useEffect, useState } from 'react';

function saved(key, allowed, fallback) {
  try { const value = localStorage.getItem(key); return allowed.includes(value) ? value : fallback; }
  catch { return fallback; }
}

export default function DisplayPreferences() {
  const [theme, setTheme] = useState(() => saved('learnon-theme', ['system', 'light', 'dark'], 'system'));
  const [size, setSize] = useState(() => saved('learnon-text-size', ['normal', 'large', 'larger'], 'normal'));
  useEffect(() => {
    const media = window.matchMedia('(prefers-color-scheme: dark)');
    const apply = () => { document.documentElement.dataset.theme = theme === 'system' ? (media.matches ? 'dark' : 'light') : theme; };
    apply(); media.addEventListener('change', apply);
    try { localStorage.setItem('learnon-theme', theme); } catch { /* Preferences still work for this session. */ }
    return () => media.removeEventListener('change', apply);
  }, [theme]);
  useEffect(() => {
    document.documentElement.dataset.textSize = size;
    try { localStorage.setItem('learnon-text-size', size); } catch { /* Optional persistence. */ }
  }, [size]);
  return <details className="display-preferences">
    <summary>Display</summary>
    <div className="display-options">
      <label className="field">Theme<select aria-label="Theme" value={theme} onChange={e => setTheme(e.target.value)}><option value="system">System</option><option value="light">Light</option><option value="dark">Dark</option></select></label>
      <label className="field">Text size<select aria-label="Text size" value={size} onChange={e => setSize(e.target.value)}><option value="normal">Normal</option><option value="large">Large</option><option value="larger">Larger</option></select></label>
    </div>
  </details>;
}
