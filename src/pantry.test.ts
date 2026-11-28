// Traditional white-box unit tests: one case per equivalence class and boundary
// of each function in pantry.ts, derived from its branches.
import { describe, expect, it } from 'vitest';
import {
  checkConsumption, createId, daysUntil, defaultExpiryPolicy, describeDaysLeft, isCalendarDate, isPantry, localDate,
  roundQuantity, thresholdPolicy, triage,
} from './pantry';

const rice = { name: 'Rice', quantity: 2.5, unit: 'kg' };
const item = { id: '1', name: 'Salt', quantity: 2, unit: 'kg', category: '', location: 'Pantry' };
const entry = { id: 'h1', text: 'Added Salt: 2 kg', time: '2026-11-22T12:00:00.000Z' };

// Fake getRandomValues that fills the requested buffer with known bytes.
const fakeBytes = (fill: (bytes: Uint8Array) => void) => ({
  getRandomValues: <T extends ArrayBufferView | null>(array: T): T => { fill(array as unknown as Uint8Array); return array; },
});

describe('roundQuantity', () => {
  it('removes binary floating-point tails', () => {
    expect(0.14 + 1).not.toBe(1.14);
    expect(roundQuantity(0.14 + 1)).toBe(1.14);
    expect(roundQuantity(0.3 - 0.1)).toBe(0.2);
  });

  it('leaves exact values unchanged', () => {
    expect(roundQuantity(2)).toBe(2);
    expect(roundQuantity(0)).toBe(0);
  });
});

describe('checkConsumption', () => {
  it('accepts a valid amount and returns the remainder', () => {
    expect(checkConsumption('0.5', rice)).toEqual({ ok: true, amount: 0.5, remaining: 2 });
  });

  it('accepts the exact amount in stock (upper boundary)', () => {
    expect(checkConsumption('2.5', rice)).toEqual({ ok: true, amount: 2.5, remaining: 0 });
  });

  it('rejects an amount just above stock', () => {
    expect(checkConsumption('2.51', rice)).toEqual({ ok: false, error: 'Cannot consume more than 2.5 kg of Rice.' });
  });

  it.each(['', '   ', 'abc', 'Infinity', '0', '-1'])('rejects %j as not a positive amount', raw => {
    expect(checkConsumption(raw, rice)).toEqual({ ok: false, error: 'Enter a positive amount to consume.' });
  });

  it('trims surrounding spaces from a valid amount', () => {
    expect(checkConsumption(' 1 ', rice)).toEqual({ ok: true, amount: 1, remaining: 1.5 });
  });
});

describe('isPantry', () => {
  it('accepts an empty pantry and a valid pantry', () => {
    expect(isPantry({ items: [], history: [] })).toBe(true);
    expect(isPantry({ items: [item], history: [entry] })).toBe(true);
  });

  it('accepts a zero quantity (lower boundary)', () => {
    expect(isPantry({ items: [{ ...item, quantity: 0 }], history: [] })).toBe(true);
  });

  it('rejects a negative quantity', () => {
    expect(isPantry({ items: [{ ...item, quantity: -0.01 }], history: [] })).toBe(false);
  });

  it('rejects non-object data and missing arrays', () => {
    expect(isPantry(null)).toBe(false);
    expect(isPantry(5)).toBe(false);
    expect(isPantry({ items: [] })).toBe(false);
    expect(isPantry({ items: {}, history: [] })).toBe(false);
  });

  it('rejects an item with a missing text field', () => {
    const { unit: _unit, ...noUnit } = item;
    expect(isPantry({ items: [noUnit], history: [] })).toBe(false);
  });

  it('accepts an item with or without a best-by date', () => {
    expect(isPantry({ items: [{ ...item, expiresOn: '2026-12-01' }], history: [] })).toBe(true);
    expect(isPantry({ items: [item], history: [] })).toBe(true);
  });

  it.each(['', '12/01/2026', '2026-02-30', 5, null])('rejects an item with expiresOn %j', expiresOn => {
    expect(isPantry({ items: [{ ...item, expiresOn }], history: [] })).toBe(false);
  });

  it('rejects a malformed history entry', () => {
    expect(isPantry({ items: [], history: [{ ...entry, id: 1 }] })).toBe(false);
  });
});

describe('createId', () => {
  it('uses randomUUID when it is available', () => {
    const source = { ...fakeBytes(() => {}), randomUUID: () => 'fixed-id' };
    expect(createId(source)).toBe('fixed-id');
  });

  it('builds a v4 UUID from getRandomValues when randomUUID is missing', () => {
    const source = fakeBytes(bytes => bytes.fill(0xff));
    expect(createId(source)).toBe('ffffffff-ffff-4fff-bfff-ffffffffffff');
  });
});

describe('isCalendarDate', () => {
  it.each(['2026-11-28', '2028-02-29', '2026-12-31'])('accepts %s', text => {
    expect(isCalendarDate(text)).toBe(true);
  });

  it.each(['', '2026-1-5', '2026-13-01', '2026-02-29', '2026-04-31', '2026-11-28T00:00', ' 2026-11-28'])('rejects %j', text => {
    expect(isCalendarDate(text)).toBe(false);
  });
});

describe('localDate', () => {
  it('formats the local calendar date with zero padding', () => {
    expect(localDate(new Date(2026, 0, 5, 23, 59))).toBe('2026-01-05');
    expect(localDate(new Date(2026, 11, 31, 0, 0))).toBe('2026-12-31');
  });
});

describe('daysUntil', () => {
  it('counts whole days in both directions', () => {
    expect(daysUntil('2026-11-28', '2026-11-28')).toBe(0);
    expect(daysUntil('2026-12-05', '2026-11-28')).toBe(7);
    expect(daysUntil('2026-11-27', '2026-11-28')).toBe(-1);
  });

  it('crosses month, year, and leap-day boundaries', () => {
    expect(daysUntil('2027-01-01', '2026-12-31')).toBe(1);
    expect(daysUntil('2028-03-01', '2028-02-28')).toBe(2);
  });

  it('is not affected by daylight-saving changes', () => {
    expect(daysUntil('2026-03-09', '2026-03-07')).toBe(2);
    expect(daysUntil('2026-11-02', '2026-10-31')).toBe(2);
  });
});

describe('triage with the default policy', () => {
  const today = '2026-11-28';
  it.each([
    ['2026-11-27', 'expired'],  // -1
    ['2026-11-28', 'use-now'],  // 0
    ['2026-11-30', 'use-now'],  // +2
    ['2026-12-01', 'use-soon'], // +3
    ['2026-12-05', 'use-soon'], // +7
    ['2026-12-06', 'stable'],   // +8
  ])('classifies %s as %s', (expiresOn, status) => {
    expect(triage({ expiresOn }, today)).toBe(status);
  });

  it('treats an item with no date, or an unreadable one, as undated', () => {
    expect(triage({}, today)).toBe('undated');
    expect(triage({ expiresOn: 'soon' }, today)).toBe('undated');
  });
});

describe('expiry policies', () => {
  it('lets a different policy change the grouping', () => {
    const strict = thresholdPolicy(0, 3);
    expect(triage({ expiresOn: '2026-11-29' }, '2026-11-28', strict)).toBe('use-soon');
    expect(triage({ expiresOn: '2026-11-29' }, '2026-11-28', defaultExpiryPolicy)).toBe('use-now');
  });
});

describe('describeDaysLeft', () => {
  it.each([
    [0, 'Expires today'], [1, 'Expires tomorrow'], [5, 'Expires in 5 days'],
    [-1, 'Expired yesterday'], [-3, 'Expired 3 days ago'],
  ])('describes %i as %j', (days, text) => {
    expect(describeDaysLeft(days)).toBe(text);
  });
});
