import { useEffect, useState, type FormEvent } from 'react';
import { api, ApiError, errorMessage } from './api';
import { addDays, buildQueue, checkConsumption, checkCost, checkDiscard, daysUntil, describeDaysLeft, discardReasons,
  isCalendarDate, localDate, queueOrder, snoozeDays, statusLabels, triage, type DiscardReason, type QueueEntry } from './pantry';
import { toPantryItem, type ServerItem } from './serverItems';
import { ServerWaste } from './ServerWaste';

type Fields = { name: string; quantity: number; unit: string; category: string; location: string; bestBy: string };
type Item = ServerItem;
type Activity = { id: string; message: string; actorName: string | null; time: string };
const empty: Fields = { name: '', quantity: 0, unit: '', category: '', location: '', bestBy: '' };

// A consume or discard being entered for one item, from the queue or the inventory list.
// Only one can be open at a time, so the form's labels stay unique on the page.
type StockAction = {
  id: string; where: 'queue' | 'inventory'; mode: 'consume' | 'discard';
  amount: string; reason: DiscardReason; cost: string;
};

const openAction = (item: { id: string; quantity: number }, mode: StockAction['mode'], where: StockAction['where']): StockAction =>
  ({ id: item.id, where, mode, amount: mode === 'discard' ? String(item.quantity) : '1', reason: 'expired', cost: '' });

export function ServerPantry() {
  const [items, setItems] = useState<Item[]>([]);
  const [activity, setActivity] = useState<Activity[]>([]);
  const [draft, setDraft] = useState<Fields>(empty);
  const [editing, setEditing] = useState<Item | null>(null);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState('');
  const [conflict, setConflict] = useState(false);
  const [query, setQuery] = useState('');
  const [action, setAction] = useState<StockAction | null>(null);
  const [today, setToday] = useState(() => localDate(new Date()));
  // Bumped after every refresh, so the waste summary reloads after a change.
  const [revision, setRevision] = useState(0);

  // Re-check the date every minute so statuses and snoozes roll over at midnight
  // without a reload. Setting the same string again does not re-render.
  useEffect(() => {
    const timer = setInterval(() => setToday(localDate(new Date())), 60_000);
    return () => clearInterval(timer);
  }, []);

  async function refresh() {
    const [nextItems, nextActivity] = await Promise.all([api<Item[]>('/items'), api<Activity[]>('/activity')]);
    setItems(nextItems); setActivity(nextActivity); setRevision(current => current + 1);
  }
  useEffect(() => {
    let active = true;
    Promise.all([api<Item[]>('/items'), api<Activity[]>('/activity')])
      .then(([list, events]) => { if (active) { setItems(list); setActivity(events); } })
      .catch(reason => { if (active) setError(errorMessage(reason)); })
      .finally(() => { if (active) setBusy(false); });
    return () => { active = false; };
  }, []);

  // Returns whether the change was saved.
  async function mutate(path: string, method: string, body?: unknown, reset = false) {
    setBusy(true); setError('');
    try {
      await api(path, method, body);
      if (reset) { setDraft(empty); setEditing(null); setConflict(false); }
      try { await refresh(); }
      catch { setError('Change saved, but the latest inventory could not load. Refresh before making another change.'); }
      return true;
    } catch (reason) {
      setError(errorMessage(reason));
      if (reason instanceof ApiError && reason.status === 409 && editing) setConflict(true);
      return false;
    } finally { setBusy(false); }
  }
  async function reload() {
    setBusy(true); setError('');
    try { await refresh(); } catch (reason) { setError(errorMessage(reason)); }
    finally { setBusy(false); }
  }
  function submit(event: FormEvent) {
    event.preventDefault();
    const bestBy = draft.bestBy.trim();
    if (bestBy && !isCalendarDate(bestBy)) { setError('Enter a valid best-by date, or leave it blank.'); return; }
    const fields = { ...draft, bestBy: bestBy || null };
    void mutate(editing ? `/items/${editing.id}` : '/items', editing ? 'PUT' : 'POST',
      editing ? { item: fields, version: editing.version } : fields, true);
  }
  function cancel() { setEditing(null); setDraft(empty); setConflict(false); }

  async function submitAction(event: FormEvent, item: Item) {
    event.preventDefault();
    if (!action) return;
    if (action.mode === 'consume') {
      const result = checkConsumption(action.amount, item);
      if (!result.ok) { setError(result.error); return; }
      if (await mutate(`/items/${item.id}/consume`, 'POST', { amount: result.amount })) setAction(null);
      return;
    }
    const result = checkDiscard(action.amount, item);
    const cost = checkCost(action.cost);
    if (!result.ok) { setError(result.error); return; }
    if (!cost.ok) { setError(cost.error); return; }
    // A blank cost is left out, so the server records it as "not recorded" rather than $0.
    if (await mutate(`/items/${item.id}/discard`, 'POST',
      { amount: result.amount, reason: action.reason, ...(cost.cost !== undefined && { cost: cost.cost }) })) setAction(null);
  }
  async function snooze(item: Item) {
    if (await mutate(`/items/${item.id}/snooze`, 'POST', { until: addDays(today, snoozeDays) }) && action?.id === item.id) setAction(null);
  }

  const byId = new Map(items.map(item => [item.id, item]));
  const queue = buildQueue(items.map(toPantryItem), today);
  const queued = queueOrder.flatMap(status => queue.groups[status]);
  const locked = busy || !!editing;
  return <main>
    <header><h1>Your household pantry</h1><p>Inventory and activity are shared with your household.</p></header>
    {error && <p role="alert" className="error">{error}</p>}
    <button className="secondary" disabled={busy} onClick={reload}>Refresh inventory</button>
    <section aria-labelledby="queue-heading">
      <h2 id="queue-heading">Action queue <span>{queued.length}</span></h2>
      {queued.length === 0 ? <p className="empty">Nothing needs attention right now.</p> :
        queueOrder.filter(status => queue.groups[status].length).map(status => <div key={status} className="queue-group">
          <h3><span className={`status status-${status}`}>{statusLabels[status]}</span> {queue.groups[status].length}</h3>
          <ul className="queue">{queue.groups[status].map(entry => <QueueRow key={entry.item.id} entry={entry}
            action={action?.id === entry.item.id && action.where === 'queue' ? action : null} locked={locked} setAction={setAction}
            onSnooze={() => void snooze(byId.get(entry.item.id)!)}
            onSubmit={event => void submitAction(event, byId.get(entry.item.id)!)} />)}</ul>
        </div>)}
      {(queue.stable > 0 || queue.snoozed > 0) && <small>
        {[queue.stable > 0 && `${queue.stable} stable`, queue.snoozed > 0 && `${queue.snoozed} snoozed until tomorrow`]
          .filter(Boolean).join(' · ')}
      </small>}
    </section>
    <section><h2>{editing ? 'Edit item' : 'Add item'}</h2>
      {conflict && <p role="alert">This item changed while you were editing. Your draft is preserved. Cancel, refresh, and reopen the item to review the latest values.</p>}
      <form onSubmit={submit}><fieldset disabled={busy}>
        {(['name', 'quantity', 'unit', 'category', 'location'] as const).map(field => <label key={field}>
          {field[0].toUpperCase() + field.slice(1)}<input name={field} type={field === 'quantity' ? 'number' : 'text'}
            required={field !== 'category'} min={field === 'quantity' ? 0 : undefined}
            step={field === 'quantity' ? '0.000001' : undefined}
            maxLength={field === 'name' ? 100 : field === 'unit' ? 30 : 50}
            value={draft[field]} onChange={event => setDraft({ ...draft, [field]: field === 'quantity' ? Number(event.target.value) : event.target.value })} />
        </label>)}
        <label>Best by (optional)<input name="bestBy" type="date" value={draft.bestBy}
          onChange={event => setDraft({ ...draft, bestBy: event.target.value })} /></label>
        <button disabled={conflict}>{editing ? 'Save item' : 'Add item'}</button>
        {editing && <button type="button" className="secondary" onClick={cancel}>Cancel edit</button>}
      </fieldset></form>
    </section>
    <section><div className="section-heading"><h2>Inventory</h2><label>Search inventory<input value={query} onChange={event => setQuery(event.target.value)} /></label></div>
      {busy && <p role="status">Loading…</p>}
      <ul className="inventory">{items.filter(item => [item.name, item.category, item.location].some(value => value.toLowerCase().includes(query.toLowerCase()))).map(item => <li key={item.id}>
        <div><h3>{item.name}</h3><p>{item.quantity} {item.unit} · {item.location}{item.category && ` · ${item.category}`}</p>
          <Expiry item={item} today={today} /></div>
        {action?.id === item.id && action.where === 'inventory'
          ? <ActionForm item={item} action={action} setAction={setAction} onSubmit={event => void submitAction(event, item)} />
          : <div className="actions">
          <button disabled={locked} className="secondary" onClick={() => { setAction(null); setEditing(item); setDraft({ name: item.name, quantity: item.quantity, unit: item.unit, category: item.category, location: item.location, bestBy: item.bestBy ?? '' }); }}>Edit</button>
          <form className="consume-form" onSubmit={event => { event.preventDefault(); const amount = Number(new FormData(event.currentTarget).get('amount')); void mutate(`/items/${item.id}/consume`, 'POST', { amount }); }}>
            <label>Consume amount<input name="amount" aria-label={`Consume amount for ${item.name}`} type="number" min="0.000001" max={item.quantity} step="0.000001" defaultValue="1" required disabled={locked} /></label>
            <button disabled={locked || item.quantity === 0}>Consume</button>
          </form>
          <button disabled={locked} className="secondary" onClick={() => mutate(`/items/${item.id}/restore`, 'POST', { amount: 1 })}>Restore 1</button>
          <button disabled={locked} className="secondary" onClick={() => { if (window.confirm(`Remove ${item.name}?`)) void mutate(`/items/${item.id}`, 'DELETE'); }}>Remove</button>
          <button disabled={locked || item.quantity === 0} className="secondary" aria-label={`Discard from inventory: ${item.name}`}
            onClick={() => setAction(openAction(item, 'discard', 'inventory'))}>Discard…</button>
        </div>}
      </li>)}</ul>
      {!busy && items.length === 0 && <p>Your pantry is empty. Add your first item above.</p>}
    </section>
    <ServerWaste revision={revision} today={today} onChange={() => void reload()} />
    <section><h2>Recent activity</h2><ul className="history">{activity.map(event => <li key={event.id}><span>{event.actorName && `${event.actorName}: `}{event.message}</span><time dateTime={event.time}>{new Date(event.time).toLocaleString()}</time></li>)}</ul></section>
  </main>;
}

// Inline form for the amount, plus the reason and estimated cost for a discard.
function ActionForm({ item, action, setAction, onSubmit }: {
  item: { name: string; unit: string }; action: StockAction; setAction: (action: StockAction | null) => void; onSubmit: (event: FormEvent) => void;
}) {
  return <form className="queue-form" onSubmit={onSubmit}>
    <label>Amount ({item.unit})
      <input inputMode="decimal" aria-label={`Amount of ${item.name} to ${action.mode}`} value={action.amount}
        onChange={event => setAction({ ...action, amount: event.target.value })} />
    </label>
    {action.mode === 'discard' && <>
      <label>Reason
        <select value={action.reason} onChange={event => setAction({ ...action, reason: event.target.value as DiscardReason })}>
          {Object.entries(discardReasons).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
        </select>
      </label>
      <label>Est. cost ($, optional)
        <input inputMode="decimal" placeholder="0.00" value={action.cost}
          onChange={event => setAction({ ...action, cost: event.target.value })} />
      </label>
    </>}
    <button type="submit" aria-label={`Confirm ${action.mode} ${item.name}`}>{action.mode === 'consume' ? 'Consume' : 'Discard'}</button>
    <button type="button" className="secondary" onClick={() => setAction(null)}>Cancel</button>
  </form>;
}

// One item in the action queue: consume, snooze, or discard it.
function QueueRow({ entry, action, locked, setAction, onSnooze, onSubmit }: {
  entry: QueueEntry; action: StockAction | null; locked: boolean;
  setAction: (action: StockAction | null) => void; onSnooze: () => void; onSubmit: (event: FormEvent) => void;
}) {
  const { item, daysLeft } = entry;
  return <li>
    <div><h4>{item.name}</h4><p>{item.quantity} {item.unit} · {describeDaysLeft(daysLeft)}</p></div>
    {action ? <ActionForm item={item} action={action} setAction={setAction} onSubmit={onSubmit} /> : <div className="actions">
      <button className="secondary" disabled={locked} onClick={() => setAction(openAction(item, 'consume', 'queue'))}
        aria-label={`Consume ${item.name} from queue`}>Consume…</button>
      <button className="secondary" disabled={locked} onClick={onSnooze} aria-label={`Snooze ${item.name} for 1 day`}>Snooze 1 day</button>
      <button className="secondary" disabled={locked} onClick={() => setAction(openAction(item, 'discard', 'queue'))}
        aria-label={`Discard ${item.name}`}>Discard…</button>
    </div>}
  </li>;
}

// Best-by date and triage status for one inventory row; nothing for undated items.
function Expiry({ item, today }: { item: Item; today: string }) {
  const status = triage(toPantryItem(item), today);
  if (!item.bestBy || status === 'undated') return null;
  return <p className="expiry">
    <span className={`status status-${status}`}>{statusLabels[status]}</span>
    {' '}{describeDaysLeft(daysUntil(item.bestBy, today))} · Best by <time dateTime={item.bestBy}>{item.bestBy}</time>
  </p>;
}
