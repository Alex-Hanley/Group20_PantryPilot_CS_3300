import { useState } from 'react';
import { discardReasons, type DiscardEvent, type DiscardReason } from './pantry';
import { categoryLabel, formatCost, noFilter, summarizeWaste, wasteCategories, type WasteFilter, type WasteRow } from './waste';

// Waste analytics: filter the recorded discards and see totals by month, category, and reason.
export function WasteSection({ discards }: { discards: DiscardEvent[] }) {
  const [filter, setFilter] = useState<WasteFilter>(noFilter);
  const summary = summarizeWaste(discards, filter);
  const filtered = Object.values(filter).some(Boolean);
  const set = (change: Partial<WasteFilter>) => setFilter(current => ({ ...current, ...change }));

  return <section aria-labelledby="waste-heading">
    <h2 id="waste-heading">Waste</h2>
    {discards.length === 0 ? <p className="empty">Discarded food will appear here. Use Discard in the queue or inventory to record it.</p> : <>
      <div className="waste-filters" role="group" aria-label="Waste filters">
        <label>From<input type="date" value={filter.from} onChange={event => set({ from: event.target.value })} /></label>
        <label>To<input type="date" value={filter.to} onChange={event => set({ to: event.target.value })} /></label>
        <label>Category
          <select value={filter.category} onChange={event => set({ category: event.target.value })}>
            <option value="">All categories</option>
            {wasteCategories(discards).map(category => <option key={category}>{category}</option>)}
          </select>
        </label>
        <label>Reason
          <select value={filter.reason} onChange={event => set({ reason: event.target.value as DiscardReason | '' })}>
            <option value="">All reasons</option>
            {Object.entries(discardReasons).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
          </select>
        </label>
        <button type="button" className="secondary" disabled={!filtered} onClick={() => setFilter(noFilter)}>Clear filters</button>
      </div>
      {filter.from && filter.to && filter.from > filter.to && <p className="hint">The From date is after the To date.</p>}
      <p className="waste-total" aria-live="polite">
        <strong>{formatCost(summary.cost)}</strong> estimated · {summary.count} {summary.count === 1 ? 'discard' : 'discards'}
        {summary.uncosted > 0 && ` · ${summary.uncosted} without a cost estimate`}
      </p>
      {summary.count === 0 ? <p className="empty">No discards match these filters.</p> : <>
        <div className="waste-breakdowns">
          <Breakdown title="By month" rows={summary.byMonth} />
          <Breakdown title="By category" rows={summary.byCategory} />
          <Breakdown title="By reason" rows={summary.byReason} />
        </div>
        <div className="table-scroll"><table className="waste-table">
          <caption>Discards</caption>
          <thead><tr><th scope="col">Date</th><th scope="col">Item</th><th scope="col">Amount</th><th scope="col">Reason</th><th scope="col">Est. cost</th></tr></thead>
          <tbody>{summary.events.map(event => <tr key={event.id}>
            <td><time dateTime={event.time}>{new Date(event.time).toLocaleDateString()}</time></td>
            <td>{event.itemName}<small> · {categoryLabel(event.category)}</small></td>
            <td>{event.quantity} {event.unit}</td>
            <td>{discardReasons[event.reason]}</td>
            <td>{event.cost === undefined ? '—' : formatCost(event.cost)}</td>
          </tr>)}</tbody>
        </table></div>
      </>}
    </>}
  </section>;
}

function Breakdown({ title, rows }: { title: string; rows: WasteRow[] }) {
  return <table className="waste-table">
    <caption>{title}</caption>
    <thead><tr><th scope="col">{title.replace('By ', '').replace(/^./, c => c.toUpperCase())}</th>
      <th scope="col">Discards</th><th scope="col">Est. cost</th></tr></thead>
    <tbody>{rows.map(row => <tr key={row.key}><th scope="row">{row.label}</th><td>{row.count}</td><td>{formatCost(row.cost)}</td></tr>)}</tbody>
  </table>;
}
