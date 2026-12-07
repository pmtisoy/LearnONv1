import { useEffect, useState } from 'react';

function saved(key, allowed, fallback) {
  try { const value = localStorage.getItem(key); return allowed.includes(value) ? value : fallback; }
  catch { return fallback; }
}

export default function DisplayPreferences() {
  const [theme, setTheme] = useState(() => saved('learnon-theme', ['light', 'dark'], window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'));
  const [size, setSize] = useState(() => saved('learnon-text-size', ['normal', 'large', 'larger'], 'normal'));
  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    try { localStorage.setItem('learnon-theme', theme); } catch { /* Preferences still work for this session. */ }
  }, [theme]);
  useEffect(() => {
    document.documentElement.dataset.textSize = size;
    try { localStorage.setItem('learnon-text-size', size); } catch { /* Optional persistence. */ }
  }, [size]);
  return <div className="display-preferences" role="group" aria-label="Display settings">
    <div className="theme-buttons" role="group" aria-label="Theme">
      {['light', 'dark'].map(value => <button key={value} type="button" aria-pressed={theme === value} onClick={() => setTheme(value)}>{value === 'light' ? 'Light' : 'Dark'}</button>)}
    </div>
    <select aria-label="Text size" value={size} onChange={e => setSize(e.target.value)}><option value="normal">Normal</option><option value="large">Large</option><option value="larger">Larger</option></select>
  </div>;
}
