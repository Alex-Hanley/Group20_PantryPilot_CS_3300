import { describe, expect, it } from 'vitest';
import { applyTheme, parseTheme, readTheme, saveTheme, themeKey } from './theme';

function memoryStorage(initial: Record<string, string> = {}) {
  const data = { ...initial };
  return {
    data,
    getItem: (key: string) => data[key] ?? null,
    setItem: (key: string, value: string) => { data[key] = value; },
    removeItem: (key: string) => { delete data[key]; },
  };
}

const broken = {
  getItem: () => { throw new Error('blocked'); },
  setItem: () => { throw new Error('blocked'); },
  removeItem: () => { throw new Error('blocked'); },
};

describe('theme preference', () => {
  it('accepts only light and dark, defaulting to system', () => {
    expect(parseTheme('light')).toBe('light');
    expect(parseTheme('dark')).toBe('dark');
    for (const value of ['system', 'DARK', '', null, undefined, 1]) expect(parseTheme(value)).toBe('system');
  });

  it('reads the saved choice and ignores unknown values', () => {
    expect(readTheme(memoryStorage({ [themeKey]: 'dark' }))).toBe('dark');
    expect(readTheme(memoryStorage({ [themeKey]: 'purple' }))).toBe('system');
    expect(readTheme(memoryStorage())).toBe('system');
  });

  it('saves explicit choices and clears the key for system', () => {
    const storage = memoryStorage();
    saveTheme(storage, 'light');
    expect(storage.data[themeKey]).toBe('light');
    saveTheme(storage, 'system');
    expect(storage.data).not.toHaveProperty(themeKey);
  });

  it('falls back quietly when storage is unavailable', () => {
    expect(readTheme(broken)).toBe('system');
    expect(readTheme(null)).toBe('system');
    expect(() => saveTheme(broken, 'dark')).not.toThrow();
    expect(() => saveTheme(null, 'dark')).not.toThrow();
  });

  it('sets data-theme for overrides and removes it for system', () => {
    const root = { dataset: {} as DOMStringMap };
    applyTheme(root, 'dark');
    expect(root.dataset.theme).toBe('dark');
    applyTheme(root, 'system');
    expect(root.dataset).not.toHaveProperty('theme');
  });
});
