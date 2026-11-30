// Waste summaries as the backend returns them (GET /api/waste/summary), converted to the
// WasteSummary shape the shared waste UI already shows.
import type { DiscardReason } from './pantry';
import type { WasteFilter, WasteRow, WasteSummary } from './waste';

type ServerEntry = {
  id: string; itemId: string; itemName: string; quantity: number; unit: string; category: string;
  reason: DiscardReason; cost: number | null; time: string;
};

// recorded counts every discard before filtering; categories lists every category used.
export type ServerWasteSummary = {
  recorded: number; count: number; cost: number; uncosted: number;
  byMonth: WasteRow[]; byCategory: WasteRow[]; byReason: WasteRow[];
  events: ServerEntry[]; categories: string[];
};

export function toWasteSummary(server: ServerWasteSummary): WasteSummary {
  return {
    count: server.count, cost: server.cost, uncosted: server.uncosted,
    byMonth: server.byMonth, byCategory: server.byCategory, byReason: server.byReason,
    events: server.events.map(({ cost, ...event }) => ({ ...event, ...(cost !== null && { cost }) })),
  };
}

// The viewer's IANA time zone, so the server puts each discard on the same calendar day
// the viewer sees. Falls back to UTC if the browser does not report one.
export const viewerZone = () => Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';

// Query string for the summary endpoint; empty filter fields are left out.
export function wasteQuery(filter: WasteFilter, zone: string): string {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(filter)) if (value) params.set(key, value);
  params.set('zone', zone);
  return `/waste/summary?${params}`;
}
