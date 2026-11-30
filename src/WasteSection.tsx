import { useState, type FormEvent } from 'react';
import { discardReasons, type DiscardEvent, type DiscardReason, type WasteGoal } from './pantry';
import {
  categoryLabel, checkGoal, formatCost, goalProgress, monthLabel, noFilter, summarizeWaste, wasteCategories, wasteCsv,
  type GoalProgress, type WasteFilter, type WasteRow, type WasteSummary,
} from './waste';

type Props = {
  discards: DiscardEvent[]; goal: WasteGoal | undefined; today: string; disabled: boolean;
  onSaveGoal: (monthlyLimit: number | null) => boolean; onError: (message: string) => void;
};

// Waste analytics: a monthly goal, then the recorded discards filtered and totalled by
// month, category, and reason, with the filtered summary available as a CSV download.
export function WasteSection({ discards, goal, today, disabled, onSaveGoal, onError }: Props) {
  const [filter, setFilter] = useState<WasteFilter>(noFilter);
  const summary = summarizeWaste(discards, filter);

  return <section aria-labelledby="waste-heading">
    <h2 id="waste-heading">Waste</h2>
    <GoalPanel limit={goal?.monthlyLimit} progress={goal && goalProgress(discards, goal.monthlyLimit, today)} disabled={disabled}
      onSaveGoal={onSaveGoal} onError={onError} />
    {discards.length === 0 ? <p className="empty">Discarded food will appear here. Use Discard in the queue or inventory to record it.</p>
      : <WasteReport summary={summary} categories={wasteCategories(discards)} filter={filter} setFilter={setFilter}
        onExport={() => download(`pantrypilot-waste-${today}.csv`, wasteCsv(summary, filter))} />}
  </section>;
}

// The filters, totals, breakdowns, and list of matching discards for one summary. Used by
// the local demo (summary calculated in the browser) and the account pantry (summary from
// the server), so both show waste the same way.
export function WasteReport({ summary, categories, filter, setFilter, onExport }: {
  summary: WasteSummary; categories: string[]; filter: WasteFilter;
  setFilter: (update: (current: WasteFilter) => WasteFilter) => void; onExport?: () => void;
}) {
  const filtered = Object.values(filter).some(Boolean);
  const set = (change: Partial<WasteFilter>) => setFilter(current => ({ ...current, ...change }));
  return <>
      <div className="waste-filters" role="group" aria-label="Waste filters">
        <label>From<input type="date" value={filter.from} onChange={event => set({ from: event.target.value })} /></label>
        <label>To<input type="date" value={filter.to} onChange={event => set({ to: event.target.value })} /></label>
        <label>Category
          <select value={filter.category} onChange={event => set({ category: event.target.value })}>
            <option value="">All categories</option>
            {categories.map(category => <option key={category}>{category}</option>)}
          </select>
        </label>
        <label>Reason
          <select value={filter.reason} onChange={event => set({ reason: event.target.value as DiscardReason | '' })}>
            <option value="">All reasons</option>
            {Object.entries(discardReasons).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
          </select>
        </label>
        <button type="button" className="secondary" disabled={!filtered} onClick={() => setFilter(() => noFilter)}>Clear filters</button>
        {onExport && <button type="button" className="secondary" disabled={summary.count === 0} onClick={onExport}>Export CSV</button>}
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
  </>;
}

function Breakdown({ title, rows }: { title: string; rows: WasteRow[] }) {
  return <table className="waste-table">
    <caption>{title}</caption>
    <thead><tr><th scope="col">{title.replace('By ', '').replace(/^./, c => c.toUpperCase())}</th>
      <th scope="col">Discards</th><th scope="col">Est. cost</th></tr></thead>
    <tbody>{rows.map(row => <tr key={row.key}><th scope="row">{row.label}</th><td>{row.count}</td><td>{formatCost(row.cost)}</td></tr>)}</tbody>
  </table>;
}

// Save text as a file in the browser. The byte-order mark lets Excel read the CSV as UTF-8.
export function download(filename: string, text: string) {
  const url = URL.createObjectURL(new Blob(['\ufeff', text], { type: 'text/csv;charset=utf-8' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 0);
}

const statusText = { 'on-track': 'On track', 'near': 'Close to the limit', 'over': 'Over the goal' };

// Set, change, or remove the monthly limit, and show this month's progress against it.
// limit is undefined when there is no goal (0 is a real goal: a zero-waste month).
// progress comes from the browser in the local demo and from the server in the account pantry.
export function GoalPanel({ limit, progress, disabled, onSaveGoal, onError }: {
  limit: number | undefined; progress: GoalProgress | undefined; disabled: boolean;
  onSaveGoal: (monthlyLimit: number | null) => boolean | Promise<boolean>; onError: (message: string) => void;
}) {
  const [draft, setDraft] = useState<string | null>(null);
  const goal = limit !== undefined;
  const editing = draft !== null || !goal;

  async function submit(event: FormEvent) {
    event.preventDefault();
    const result = checkGoal(draft ?? '');
    if (!result.ok) return onError(result.error);
    if (await onSaveGoal(result.limit)) setDraft(null);
  }

  return <div className="goal" role="group" aria-labelledby="goal-heading">
    <h3 id="goal-heading">Monthly goal</h3>
    {progress && <>
      <p className="goal-amount"><strong>{formatCost(progress.spent)}</strong> of {formatCost(progress.limit)} in {monthLabel(progress.month)}</p>
      <meter aria-label="Waste this month compared with the goal" min={0} max={Math.max(progress.limit, progress.spent, 0.01)}
        value={progress.spent} low={progress.limit * 0.8} high={progress.limit} optimum={0} />
      <p className={`goal-status goal-${progress.status}`}>
        {statusText[progress.status]} · {progress.status === 'over'
          ? `${formatCost(progress.spent - progress.limit)} over`
          : `${formatCost(progress.remaining)} left`} with {progress.daysLeft} {progress.daysLeft === 1 ? 'day' : 'days'} to go this month
      </p>
      <small>
        Last month ({monthLabel(progress.previousMonth)}): {formatCost(progress.previousSpent)}
        {progress.uncosted > 0 && ` · ${progress.uncosted} ${progress.uncosted === 1 ? 'discard' : 'discards'} this month without a cost estimate ${progress.uncosted === 1 ? 'is' : 'are'} not counted`}
      </small>
    </>}
    {editing ? <form className="goal-form" onSubmit={event => void submit(event)}>
      {!goal && <p className="empty">Set a limit on the estimated cost of food thrown away each month.</p>}
      <label>Monthly limit ($)
        <input inputMode="decimal" placeholder="25.00" value={draft ?? ''} disabled={disabled}
          onChange={event => setDraft(event.target.value)} />
      </label>
      <button type="submit" disabled={disabled}>{goal ? 'Save goal' : 'Set goal'}</button>
      {goal && <button type="button" className="secondary" onClick={() => setDraft(null)}>Cancel</button>}
    </form> : <div className="actions">
      <button type="button" className="secondary" disabled={disabled} onClick={() => setDraft(String(limit))}>Change goal</button>
      <button type="button" className="secondary" disabled={disabled}
        onClick={() => { if (window.confirm('Remove the monthly waste goal?')) void onSaveGoal(null); }}>Remove goal</button>
    </div>}
  </div>;
}
