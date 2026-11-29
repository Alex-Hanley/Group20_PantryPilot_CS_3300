// Waste analytics (MMF 5). Everything here is calculated from the immutable discard
// events; nothing is stored separately, so the summary can never drift from the events.
import { discardReasons, localDate, type DiscardEvent, type DiscardReason } from './pantry';

// from/to are inclusive local calendar dates (YYYY-MM-DD); '' means no limit.
export type WasteFilter = { from: string; to: string; category: string; reason: DiscardReason | '' };
export const noFilter: WasteFilter = { from: '', to: '', category: '', reason: '' };

export type WasteRow = { key: string; label: string; count: number; cost: number };
export type WasteSummary = {
  events: DiscardEvent[]; count: number; cost: number; uncosted: number;
  byMonth: WasteRow[]; byCategory: WasteRow[]; byReason: WasteRow[];
};

// Discard times are stored in UTC; filters and months use the viewer's local calendar date.
export type DayOf = (time: string) => string;
const localDayOf: DayOf = time => localDate(new Date(time));

export const categoryLabel = (category: string) => category || 'Uncategorized';

const monthNames = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
export const monthLabel = (month: string) => `${monthNames[Number(month.slice(5, 7)) - 1]} ${month.slice(0, 4)}`;

// Add cents as whole numbers so sums like 0.1 + 0.2 stay exact.
const addCost = (total: number, cost: number | undefined) => (Math.round(total * 100) + Math.round((cost ?? 0) * 100)) / 100;

export function matchesFilter(event: DiscardEvent, filter: WasteFilter, dayOf: DayOf = localDayOf): boolean {
  const day = dayOf(event.time);
  return (!filter.from || day >= filter.from) && (!filter.to || day <= filter.to)
    && (!filter.category || categoryLabel(event.category) === filter.category)
    && (!filter.reason || event.reason === filter.reason);
}

function groupBy(events: DiscardEvent[], keyOf: (event: DiscardEvent) => string, labelOf: (key: string) => string) {
  const rows = new Map<string, WasteRow>();
  for (const event of events) {
    const key = keyOf(event);
    const row = rows.get(key) ?? { key, label: labelOf(key), count: 0, cost: 0 };
    row.count++;
    row.cost = addCost(row.cost, event.cost);
    rows.set(key, row);
  }
  return [...rows.values()];
}

// Most costly first, then most frequent, then alphabetical, so the order is stable.
const byImpact = (a: WasteRow, b: WasteRow) => b.cost - a.cost || b.count - a.count || a.label.localeCompare(b.label);

export function summarizeWaste(all: DiscardEvent[], filter: WasteFilter = noFilter, dayOf: DayOf = localDayOf): WasteSummary {
  const events = all.filter(event => matchesFilter(event, filter, dayOf))
    .sort((a, b) => b.time.localeCompare(a.time));
  return {
    events,
    count: events.length,
    cost: events.reduce((total, event) => addCost(total, event.cost), 0),
    uncosted: events.filter(event => event.cost === undefined).length,
    byMonth: groupBy(events, event => dayOf(event.time).slice(0, 7), monthLabel).sort((a, b) => a.key.localeCompare(b.key)),
    byCategory: groupBy(events, event => categoryLabel(event.category), key => key).sort(byImpact),
    byReason: groupBy(events, event => event.reason, key => discardReasons[key as DiscardReason]).sort(byImpact),
  };
}

// Category choices for the filter, from every recorded discard (not just the filtered ones).
export const wasteCategories = (events: DiscardEvent[]) =>
  [...new Set(events.map(event => categoryLabel(event.category)))].sort((a, b) => a.localeCompare(b));

export const formatCost = (cost: number) => cost.toLocaleString('en-US', { style: 'currency', currency: 'USD' });
