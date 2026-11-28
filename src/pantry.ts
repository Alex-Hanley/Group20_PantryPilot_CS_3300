// expiresOn is an optional calendar date (YYYY-MM-DD) with no time zone, so the
// same date shows the same status wherever the pantry is opened.
export type Item = { id: string; name: string; quantity: number; unit: string; category: string; location: string; expiresOn?: string };
export type HistoryEntry = { id: string; text: string; time: string };
export type Pantry = { items: Item[]; history: HistoryEntry[] };

// Trim floating-point noise (e.g. 0.14 + 1 = 1.1400000000000001) from stored quantities.
export const roundQuantity = (value: number) => Number(value.toPrecision(15));

const isRecord = (value: unknown): value is Record<string, unknown> => typeof value === 'object' && value !== null;

function isItem(value: unknown): value is Item {
  return isRecord(value) && typeof value.id === 'string'
    && ['name', 'unit', 'category', 'location'].every(key => typeof value[key] === 'string')
    && typeof value.quantity === 'number' && Number.isFinite(value.quantity) && value.quantity >= 0
    && (value.expiresOn === undefined || (typeof value.expiresOn === 'string' && isCalendarDate(value.expiresOn)));
}

function isHistoryEntry(value: unknown): value is HistoryEntry {
  return isRecord(value) && typeof value.id === 'string' && typeof value.text === 'string' && typeof value.time === 'string';
}

// Structural check for data read back from browser storage.
export function isPantry(data: unknown): data is Pantry {
  return isRecord(data) && Array.isArray(data.items) && Array.isArray(data.history)
    && data.items.every(isItem) && data.history.every(isHistoryEntry);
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

// Validate a typed consume amount against the stock on hand.
export function checkConsumption(raw: string, item: Pick<Item, 'name' | 'quantity' | 'unit'>): Consumption {
  const text = raw.trim();
  const amount = Number(text);
  if (!text || !Number.isFinite(amount) || amount <= 0) return { ok: false, error: 'Enter a positive amount to consume.' };
  if (amount > item.quantity) return { ok: false, error: `Cannot consume more than ${item.quantity} ${item.unit} of ${item.name}.` };
  return { ok: true, amount, remaining: roundQuantity(item.quantity - amount) };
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
