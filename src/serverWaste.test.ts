import { describe, expect, it } from 'vitest';
import { noFilter, wasteCsv } from './waste';
import { toWasteSummary, wasteQuery, type ServerWasteSummary } from './serverWasteData';

const server: ServerWasteSummary = {
  recorded: 3, count: 2, cost: 4, uncosted: 1,
  byMonth: [{ key: '2026-11', label: 'Nov 2026', count: 2, cost: 4 }],
  byCategory: [{ key: 'Dairy', label: 'Dairy', count: 2, cost: 4 }],
  byReason: [{ key: 'expired', label: 'Expired', count: 2, cost: 4 }],
  events: [
    { id: 'a', itemId: 'm', itemName: 'Milk', quantity: 1, unit: 'gal', category: 'Dairy', reason: 'expired', cost: 4, time: '2026-11-20T15:00:00Z' },
    { id: 'b', itemId: 'c', itemName: 'Cheese', quantity: 0.5, unit: 'lb', category: 'Dairy', reason: 'expired', cost: null, time: '2026-11-10T15:00:00Z' },
  ],
  categories: ['Dairy', 'Uncategorized'],
};

describe('toWasteSummary', () => {
  it('keeps the totals and rows and turns a null cost into "not recorded"', () => {
    const summary = toWasteSummary(server);
    expect(summary).toMatchObject({ count: 2, cost: 4, uncosted: 1, byMonth: server.byMonth });
    expect(summary.events[0]).toEqual({ id: 'a', itemId: 'm', itemName: 'Milk', quantity: 1, unit: 'gal', category: 'Dairy', reason: 'expired', cost: 4, time: '2026-11-20T15:00:00Z' });
    expect(summary.events[1]).not.toHaveProperty('cost');
  });

  it('can be exported with the same CSV as the local demo', () => {
    expect(wasteCsv(toWasteSummary(server), noFilter)).toContain('Category,Dairy,2,4.00\r\n');
  });
});

describe('wasteQuery', () => {
  it('sends only the filters that are set, plus the time zone', () => {
    expect(wasteQuery(noFilter, 'UTC')).toBe('/waste/summary?zone=UTC');
    expect(wasteQuery({ from: '2026-11-01', to: '', category: 'Fruit & veg', reason: 'spoiled' }, 'America/New_York'))
      .toBe('/waste/summary?from=2026-11-01&category=Fruit+%26+veg&reason=spoiled&zone=America%2FNew_York');
  });
});
