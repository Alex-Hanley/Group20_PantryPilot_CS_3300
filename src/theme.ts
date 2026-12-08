// Theme preference: 'system' follows the OS setting, 'light' and 'dark' override it.
// index.html applies the saved choice before React loads so the page does not flash.
export type ThemePreference = 'system' | 'light' | 'dark';

export const themeKey = 'pantrypilot.theme';
export const themeOptions: { value: ThemePreference; label: string }[] = [
  { value: 'system', label: 'System' },
  { value: 'light', label: 'Light' },
  { value: 'dark', label: 'Dark' },
];

export function parseTheme(value: unknown): ThemePreference {
  return value === 'light' || value === 'dark' ? value : 'system';
}

// Storage can be missing or throw (private mode, blocked site data). In that case the
// theme falls back to the OS setting, and a picked theme lasts only for this visit.
export function browserStorage(): Storage | null {
  try { return window.localStorage; } catch { return null; }
}

export function readTheme(storage: Pick<Storage, 'getItem'> | null): ThemePreference {
  try { return parseTheme(storage?.getItem(themeKey)); } catch { return 'system'; }
}

export function saveTheme(storage: Pick<Storage, 'setItem' | 'removeItem'> | null, theme: ThemePreference) {
  try {
    if (theme === 'system') storage?.removeItem(themeKey);
    else storage?.setItem(themeKey, theme);
  } catch { /* Ignore; see above. */ }
}

export function applyTheme(root: { dataset: DOMStringMap }, theme: ThemePreference) {
  if (theme === 'system') delete root.dataset.theme;
  else root.dataset.theme = theme;
}
