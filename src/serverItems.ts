// Items as the backend returns them, and the conversion to the pantry Item shape that the
// shared expiry logic in pantry.ts (triage, buildQueue) already works on.
import type { Item } from './pantry';

// bestBy and snoozedUntil are YYYY-MM-DD dates or null.
export type ServerItem = {
  id: string; name: string; quantity: number; unit: string; category: string; location: string;
  bestBy: string | null; snoozedUntil: string | null; version: number; updatedAt: string;
};

export function toPantryItem(item: ServerItem): Item {
  return {
    id: item.id, name: item.name, quantity: item.quantity, unit: item.unit, category: item.category, location: item.location,
    ...(item.bestBy && { expiresOn: item.bestBy }), ...(item.snoozedUntil && { snoozedUntil: item.snoozedUntil }),
  };
}
