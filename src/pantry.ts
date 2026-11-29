// expiresOn is an optional calendar date (YYYY-MM-DD) with no time zone, so the
// same date shows the same status wherever the pantry is opened. While today is before
// snoozedUntil (also YYYY-MM-DD), the item is left out of the action queue.
export type Item = {
  id: string; name: string; quantity: number; unit: string; category: string; location: string;
  expiresOn?: string; snoozedUntil?: string;
};
export type HistoryEntry = { id: string; text: string; time: string };

export const discardReasons = { expired: 'Expired', spoiled: 'Spoiled', leftovers: 'Uneaten leftovers', other: 'Other' } as const;
export type DiscardReason = keyof typeof discardReasons;
// One discarded amount, kept as structured data (not just history text) so waste
// analytics (MMF 5) can be calculated from it. Entries are only ever appended.
// cost is the optional estimated value of what was thrown away, in dollars.
export type DiscardEvent = {
  id: string; itemId: string; itemName: string; quantity: number; unit: string; category: string;
  reason: DiscardReason; time: string; cost?: number;
};
// A standing monthly limit, in dollars, on the estimated cost of discarded food.
export type WasteGoal = { monthlyLimit: number };
// discards and wasteGoal are optional so pantries saved before they existed still load.
export type Pantry = { items: Item[]; history: HistoryEntry[]; discards?: DiscardEvent[]; wasteGoal?: WasteGoal };

// Trim floating-point noise (e.g. 0.14 + 1 = 1.1400000000000001) from stored quantities.
export const roundQuantity = (value: number) => Number(value.toPrecision(15));

const isRecord = (value: unknown): value is Record<string, unknown> => typeof value === 'object' && value !== null;

function isItem(value: unknown): value is Item {
  return isRecord(value) && typeof value.id === 'string'
    && ['name', 'unit', 'category', 'location'].every(key => typeof value[key] === 'string')
    && typeof value.quantity === 'number' && Number.isFinite(value.quantity) && value.quantity >= 0
    && isOptionalDate(value.expiresOn) && isOptionalDate(value.snoozedUntil);
}

const isOptionalDate = (value: unknown) => value === undefined || (typeof value === 'string' && isCalendarDate(value));

function isDiscardEvent(value: unknown): value is DiscardEvent {
  return isRecord(value) && ['id', 'itemId', 'itemName', 'unit', 'category', 'time'].every(key => typeof value[key] === 'string')
    && typeof value.quantity === 'number' && Number.isFinite(value.quantity) && value.quantity > 0
    && typeof value.reason === 'string' && Object.hasOwn(discardReasons, value.reason)
    && (value.cost === undefined || (typeof value.cost === 'number' && Number.isFinite(value.cost) && value.cost >= 0));
}

function isHistoryEntry(value: unknown): value is HistoryEntry {
  return isRecord(value) && typeof value.id === 'string' && typeof value.text === 'string' && typeof value.time === 'string';
}

// Structural check for data read back from browser storage.
export function isPantry(data: unknown): data is Pantry {
  return isRecord(data) && Array.isArray(data.items) && Array.isArray(data.history)
    && data.items.every(isItem) && data.history.every(isHistoryEntry)
    && (data.discards === undefined || (Array.isArray(data.discards) && data.discards.every(isDiscardEvent)))
    && (data.wasteGoal === undefined || (isRecord(data.wasteGoal) && typeof data.wasteGoal.monthlyLimit === 'number'
      && Number.isFinite(data.wasteGoal.monthlyLimit) && data.wasteGoal.monthlyLimit >= 0));
}

type IdSource = Pick<Crypto, 'getRandomValues'> & { randomUUID?: () => string };

// crypto.randomUUID only exists on HTTPS and localhost. Over plain HTTP (e.g. a phone
// on the LAN hitting `vite --host`) build a v4 UUID from getRandomValues instead.
export function createId(source: IdSource): string {
  if (typeof source.randomUUID === 'function') return source.randomUUID();
  const bytes = source.getRandomValues(new Uint8Array(16));
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('');
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

export type Consumption = { ok: true; amount: number; remaining: number } | { ok: false; error: string };

// Validate a typed amount to take out of stock (consume or discard) against the stock on hand.
function checkAmount(raw: string, item: Pick<Item, 'name' | 'quantity' | 'unit'>, verb: 'consume' | 'discard'): Consumption {
  const text = raw.trim();
  const amount = Number(text);
  if (!text || !Number.isFinite(amount) || amount <= 0) return { ok: false, error: `Enter a positive amount to ${verb}.` };
  if (amount > item.quantity) return { ok: false, error: `Cannot ${verb} more than ${item.quantity} ${item.unit} of ${item.name}.` };
  return { ok: true, amount, remaining: roundQuantity(item.quantity - amount) };
}

export const checkConsumption = (raw: string, item: Pick<Item, 'name' | 'quantity' | 'unit'>) => checkAmount(raw, item, 'consume');
export const checkDiscard = (raw: string, item: Pick<Item, 'name' | 'quantity' | 'unit'>) => checkAmount(raw, item, 'discard');

export type CostCheck = { ok: true; cost?: number } | { ok: false; error: string };

// Validate an optional estimated cost: blank means "not recorded"; otherwise a dollar
// amount of zero or more (a leading $ is allowed), rounded to the cent.
export function checkCost(raw: string): CostCheck {
  const text = raw.trim().replace(/^\$/, '');
  if (!text) return { ok: true };
  const cost = Number(text);
  if (!Number.isFinite(cost) || cost < 0) return { ok: false, error: 'Enter an estimated cost of zero or more, or leave it blank.' };
  return { ok: true, cost: Math.round(cost * 100) / 100 };
}

// Day number (days since 1970-01-01) for a YYYY-MM-DD string, or NaN if it is not a real date.
// Uses UTC so daylight-saving changes never make a day 23 or 25 hours long.
function dayNumber(text: string): number {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(text);
  if (!match) return NaN;
  const [year, month, day] = match.slice(1).map(Number);
  const time = Date.UTC(year, month - 1, day);
  const date = new Date(time);
  // Date.UTC rolls 2026-02-30 over to March 2; reject anything that did not round-trip.
  if (date.getUTCFullYear() !== year || date.getUTCMonth() !== month - 1 || date.getUTCDate() !== day) return NaN;
  return time / 86_400_000;
}

export const isCalendarDate = (text: string) => !Number.isNaN(dayNumber(text));

// Today's calendar date in the viewer's local time zone, as YYYY-MM-DD.
export function localDate(now: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

// Whole days from `today` until `expiresOn` (negative once the date has passed).
export const daysUntil = (expiresOn: string, today: string) => dayNumber(expiresOn) - dayNumber(today);

export type ExpiryStatus = 'expired' | 'use-now' | 'use-soon' | 'stable';
export type Triage = ExpiryStatus | 'undated';

// Strategy: an expiry policy maps the days left to a status. Swap the policy to change
// the grouping rules without touching triage() or the UI.
export type ExpiryPolicy = (daysLeft: number) => ExpiryStatus;

export const thresholdPolicy = (useNowDays: number, useSoonDays: number): ExpiryPolicy => daysLeft =>
  daysLeft < 0 ? 'expired' : daysLeft <= useNowDays ? 'use-now' : daysLeft <= useSoonDays ? 'use-soon' : 'stable';

// Default: use now through 2 days out, use soon through 7 days out.
export const defaultExpiryPolicy = thresholdPolicy(2, 7);

export function triage(item: Pick<Item, 'expiresOn'>, today: string, policy: ExpiryPolicy = defaultExpiryPolicy): Triage {
  if (item.expiresOn === undefined) return 'undated';
  const daysLeft = daysUntil(item.expiresOn, today);
  return Number.isNaN(daysLeft) ? 'undated' : policy(daysLeft);
}

export const statusLabels: Record<ExpiryStatus, string> = {
  'expired': 'Expired', 'use-now': 'Use now', 'use-soon': 'Use soon', 'stable': 'Stable',
};

// Plain-language countdown shown next to the status, e.g. "Expires tomorrow".
export function describeDaysLeft(daysLeft: number): string {
  if (daysLeft === 0) return 'Expires today';
  if (daysLeft === 1) return 'Expires tomorrow';
  if (daysLeft === -1) return 'Expired yesterday';
  return daysLeft > 0 ? `Expires in ${daysLeft} days` : `Expired ${-daysLeft} days ago`;
}

// The calendar date `days` after a YYYY-MM-DD date (assumes a valid date).
export function addDays(date: string, days: number): string {
  const result = new Date((dayNumber(date) + days) * 86_400_000);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${result.getUTCFullYear()}-${pad(result.getUTCMonth() + 1)}-${pad(result.getUTCDate())}`;
}

// Snoozing hides an item from the queue for the rest of today; it returns tomorrow.
export const snoozeDays = 1;
export const isSnoozed = (item: Pick<Item, 'snoozedUntil'>, today: string) =>
  item.snoozedUntil !== undefined && daysUntil(item.snoozedUntil, today) > 0;

export type QueueStatus = Exclude<ExpiryStatus, 'stable'>;
export type QueueEntry = { item: Item; status: QueueStatus; daysLeft: number };
export const queueOrder: QueueStatus[] = ['expired', 'use-now', 'use-soon'];

// Items that need attention, grouped by status. Each in-stock, dated, non-snoozed item
// appears in exactly one group (or none if stable), most urgent first within a group.
export function buildQueue(items: Item[], today: string, policy: ExpiryPolicy = defaultExpiryPolicy) {
  const groups: Record<QueueStatus, QueueEntry[]> = { 'expired': [], 'use-now': [], 'use-soon': [] };
  let stable = 0, snoozed = 0;
  for (const item of items) {
    const status = triage(item, today, policy);
    if (item.quantity === 0 || status === 'undated') continue;
    if (status === 'stable') stable++;
    else if (isSnoozed(item, today)) snoozed++;
    else groups[status].push({ item, status, daysLeft: daysUntil(item.expiresOn!, today) });
  }
  for (const group of Object.values(groups)) {
    group.sort((a, b) => a.daysLeft - b.daysLeft || a.item.name.localeCompare(b.item.name));
  }
  return { groups, stable, snoozed };
}
