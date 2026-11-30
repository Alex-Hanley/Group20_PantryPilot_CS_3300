import { describe, expect, it } from 'vitest';
import { buildQueue } from './pantry';
import { toPantryItem, type ServerItem } from './serverItems';

const milk: ServerItem = {
  id: 'm', name: 'Milk', quantity: 1, unit: 'gal', category: 'Dairy', location: 'Fridge',
  bestBy: '2026-11-29', snoozedUntil: null, version: 0, updatedAt: '2026-11-28T12:00:00Z',
};

describe('toPantryItem', () => {
  it('maps the best-by date to expiresOn and leaves out null dates', () => {
    expect(toPantryItem(milk)).toEqual({ id: 'm', name: 'Milk', quantity: 1, unit: 'gal', category: 'Dairy', location: 'Fridge', expiresOn: '2026-11-29' });
  });

  it('keeps a snooze so the queue can hide the item', () => {
    const item = toPantryItem({ ...milk, snoozedUntil: '2026-11-29' });
    expect(item.snoozedUntil).toBe('2026-11-29');
    expect(buildQueue([item], '2026-11-28').snoozed).toBe(1);
    expect(buildQueue([item], '2026-11-29').groups['use-now']).toHaveLength(1);
  });

  it('treats an undated server item as undated', () => {
    const item = toPantryItem({ ...milk, bestBy: null });
    expect(item).not.toHaveProperty('expiresOn');
    expect(buildQueue([item], '2026-11-28')).toEqual({ groups: { 'expired': [], 'use-now': [], 'use-soon': [] }, stable: 0, snoozed: 0 });
  });
});
