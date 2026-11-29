// White-box unit tests for the waste analytics in waste.ts.
import { describe, expect, it } from 'vitest';
import type { DiscardEvent } from './pantry';
import { formatCost, matchesFilter, monthLabel, noFilter, summarizeWaste, wasteCategories } from './waste';

// Use the UTC date so results do not depend on the machine's time zone.
const dayOf = (time: string) => time.slice(0, 10);

let next = 0;
const event = (extra: Partial<DiscardEvent>): DiscardEvent => ({
  id: `d${next++}`, itemId: 'i', itemName: 'Milk', quantity: 1, unit: 'gal', category: 'Dairy',
  reason: 'expired', time: '2026-11-10T12:00:00.000Z', ...extra,
});

const events = [
  event({ itemName: 'Milk', cost: 3.5, time: '2026-10-05T12:00:00.000Z' }),
  event({ itemName: 'Yogurt', cost: 1.25, reason: 'spoiled', time: '2026-11-02T12:00:00.000Z' }),
  event({ itemName: 'Bread', category: 'Bakery', cost: 2, time: '2026-11-20T12:00:00.000Z' }),
  event({ itemName: 'Soup', category: '', reason: 'leftovers', time: '2026-11-27T12:00:00.000Z' }),
];

describe('matchesFilter', () => {
  it('matches everything with no filter', () => {
    expect(events.every(e => matchesFilter(e, noFilter, dayOf))).toBe(true);
  });

  it('treats from and to as inclusive dates', () => {
    const e = events[2]; // 2026-11-20
    expect(matchesFilter(e, { ...noFilter, from: '2026-11-20', to: '2026-11-20' }, dayOf)).toBe(true);
    expect(matchesFilter(e, { ...noFilter, from: '2026-11-21' }, dayOf)).toBe(false);
    expect(matchesFilter(e, { ...noFilter, to: '2026-11-19' }, dayOf)).toBe(false);
  });

  it('matches category by label, including Uncategorized, and reason by key', () => {
    expect(matchesFilter(events[3], { ...noFilter, category: 'Uncategorized' }, dayOf)).toBe(true);
    expect(matchesFilter(events[2], { ...noFilter, category: 'Dairy' }, dayOf)).toBe(false);
    expect(matchesFilter(events[1], { ...noFilter, reason: 'spoiled' }, dayOf)).toBe(true);
    expect(matchesFilter(events[0], { ...noFilter, reason: 'spoiled' }, dayOf)).toBe(false);
  });
});

describe('summarizeWaste', () => {
  it('totals cost and counts, noting discards without a cost', () => {
    const summary = summarizeWaste(events, noFilter, dayOf);
    expect(summary).toMatchObject({ count: 4, cost: 6.75, uncosted: 1 });
    expect(summary.events.map(e => e.itemName)).toEqual(['Soup', 'Bread', 'Yogurt', 'Milk']); // newest first
  });

  it('groups by month in date order', () => {
    expect(summarizeWaste(events, noFilter, dayOf).byMonth).toEqual([
      { key: '2026-10', label: 'Oct 2026', count: 1, cost: 3.5 },
      { key: '2026-11', label: 'Nov 2026', count: 3, cost: 3.25 },
    ]);
  });

  it('groups by category and reason, most costly first', () => {
    const summary = summarizeWaste(events, noFilter, dayOf);
    expect(summary.byCategory.map(r => [r.label, r.count, r.cost])).toEqual([
      ['Dairy', 2, 4.75], ['Bakery', 1, 2], ['Uncategorized', 1, 0],
    ]);
    expect(summary.byReason.map(r => [r.label, r.count, r.cost])).toEqual([
      ['Expired', 2, 5.5], ['Spoiled', 1, 1.25], ['Uneaten leftovers', 1, 0],
    ]);
  });

  it('breaks cost ties by count, then by name', () => {
    const tied = [
      event({ category: 'B', cost: 1 }), event({ category: 'A', cost: 1 }),
      event({ category: 'C', cost: 0.5 }), event({ category: 'C', cost: 0.5 }),
    ];
    expect(summarizeWaste(tied, noFilter, dayOf).byCategory.map(r => r.label)).toEqual(['C', 'A', 'B']);
  });

  it('applies the filter before grouping', () => {
    const summary = summarizeWaste(events, { ...noFilter, from: '2026-11-01', category: 'Dairy' }, dayOf);
    expect(summary).toMatchObject({ count: 1, cost: 1.25, uncosted: 0 });
    expect(summary.byMonth.map(r => r.key)).toEqual(['2026-11']);
  });

  it('adds cents without floating-point drift', () => {
    const summary = summarizeWaste([event({ cost: 0.1 }), event({ cost: 0.2 })], noFilter, dayOf);
    expect(summary.cost).toBe(0.3);
    expect(summary.byReason[0].cost).toBe(0.3);
  });

  it('returns an empty summary for no events', () => {
    expect(summarizeWaste([], noFilter, dayOf)).toEqual({
      events: [], count: 0, cost: 0, uncosted: 0, byMonth: [], byCategory: [], byReason: [],
    });
  });

  it('uses the local calendar day by default', () => {
    const local = new Date(2026, 10, 15, 23, 30).toISOString();
    expect(summarizeWaste([event({ time: local })]).byMonth[0].key).toBe('2026-11');
    expect(matchesFilter(event({ time: local }), { ...noFilter, from: '2026-11-15', to: '2026-11-15' })).toBe(true);
  });
});

describe('helpers', () => {
  it('lists each category label once, sorted', () => {
    expect(wasteCategories(events)).toEqual(['Bakery', 'Dairy', 'Uncategorized']);
  });

  it('labels months and formats dollars', () => {
    expect(monthLabel('2026-01')).toBe('Jan 2026');
    expect(monthLabel('2026-12')).toBe('Dec 2026');
    expect(formatCost(6.75)).toBe('$6.75');
    expect(formatCost(1234)).toBe('$1,234.00');
  });
});
