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

// ---- Monthly goal ----

export type GoalCheck = { ok: true; limit: number } | { ok: false; error: string };

// Validate a typed monthly limit: a dollar amount of zero or more (a leading $ is allowed).
// Zero is allowed and means a zero-waste month.
export function checkGoal(raw: string): GoalCheck {
  const text = raw.trim().replace(/^\$/, '');
  const limit = Number(text);
  if (!text || !Number.isFinite(limit) || limit < 0) return { ok: false, error: 'Enter a monthly limit of zero dollars or more.' };
  return { ok: true, limit: Math.round(limit * 100) / 100 };
}

// Share of the limit at which progress turns from "on track" to "close to the limit".
export const goalWarningShare = 0.8;

export type GoalStatus = 'on-track' | 'near' | 'over';
export type GoalProgress = {
  month: string; spent: number; limit: number; remaining: number; status: GoalStatus;
  uncosted: number; daysLeft: number; previousMonth: string; previousSpent: number;
};

const monthOf = (date: string) => date.slice(0, 7);
function previousMonthOf(month: string) {
  const [year, m] = month.split('-').map(Number);
  return m === 1 ? `${year - 1}-12` : `${year}-${String(m - 1).padStart(2, '0')}`;
}

// Progress for the month containing `today`, from every discard (filters do not apply).
export function goalProgress(all: DiscardEvent[], limit: number, today: string, dayOf: DayOf = localDayOf): GoalProgress {
  const month = monthOf(today);
  const previousMonth = previousMonthOf(month);
  const inMonth = (m: string) => all.filter(event => monthOf(dayOf(event.time)) === m);
  const thisMonth = inMonth(month);
  const spent = thisMonth.reduce((total, event) => addCost(total, event.cost), 0);
  const [year, m, day] = today.split('-').map(Number);
  const daysInMonth = new Date(Date.UTC(year, m, 0)).getUTCDate();
  return {
    month, spent, limit,
    remaining: Math.max(0, addCost(limit, -spent)),
    status: spent > limit ? 'over' : limit > 0 && spent >= limit * goalWarningShare ? 'near' : 'on-track',
    uncosted: thisMonth.filter(event => event.cost === undefined).length,
    daysLeft: daysInMonth - day + 1, // including today
    previousMonth,
    previousSpent: inMonth(previousMonth).reduce((total, event) => addCost(total, event.cost), 0),
  };
}

// ---- CSV export ----

export function describeFilter(filter: WasteFilter): string {
  const dates = filter.from || filter.to ? `${filter.from || 'any date'} to ${filter.to || 'any date'}` : 'All dates';
  return [dates, filter.category || 'All categories', filter.reason ? discardReasons[filter.reason] : 'All reasons'].join('; ');
}

// Quote a CSV field when needed, and neutralize text a spreadsheet would run as a formula.
export function csvField(value: string | number): string {
  let text = String(value);
  if (typeof value === 'string' && /^[=+\-@\t\r]/.test(text)) text = `'${text}`;
  return /[",\r\n]/.test(text) ? `"${text.replaceAll('"', '""')}"` : text;
}

// The summary currently on screen, one row per total and breakdown line.
export function wasteCsv(summary: WasteSummary, filter: WasteFilter): string {
  const rows: (string | number)[][] = [
    ['Section', 'Name', 'Discards', 'Estimated cost (USD)'],
    ['Filter', describeFilter(filter), '', ''],
    ['Total', 'All matching discards', summary.count, summary.cost.toFixed(2)],
    ['Total', 'Without a cost estimate', summary.uncosted, ''],
    ...summary.byMonth.map(row => ['Month', row.label, row.count, row.cost.toFixed(2)]),
    ...summary.byCategory.map(row => ['Category', row.label, row.count, row.cost.toFixed(2)]),
    ...summary.byReason.map(row => ['Reason', row.label, row.count, row.cost.toFixed(2)]),
  ];
  return rows.map(row => row.map(csvField).join(',')).join('\r\n') + '\r\n';
}
