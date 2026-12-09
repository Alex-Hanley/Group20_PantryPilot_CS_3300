import { useState } from 'react';
import { applyTheme, browserStorage, parseTheme, readTheme, saveTheme, themeOptions } from './theme';

export function ThemeToggle() {
  const [theme, setTheme] = useState(() => readTheme(browserStorage()));
  return <label className="theme-select">Theme
    <select aria-label="Theme preference" value={theme} onChange={event => {
      const next = parseTheme(event.target.value);
      setTheme(next);
      saveTheme(browserStorage(), next);
      applyTheme(document.documentElement, next);
    }}>
      {themeOptions.map(option => <option key={option.value} value={option.value}>{option.label}</option>)}
    </select>
  </label>;
}
