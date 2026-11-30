import { AccountGate } from './AccountGate';
import { ServerPantry } from './ServerPantry';
import { useEffect, useState, type FormEvent } from 'react';
import { createRoot } from 'react-dom/client';
import './style.css';
import { addDays, buildQueue, checkConsumption, checkCost, checkDiscard, createId, daysUntil, describeDaysLeft, discardReasons,
  isCalendarDate, isPantry, localDate, queueOrder, roundQuantity, snoozeDays, statusLabels, triage,
  type DiscardEvent, type DiscardReason, type Item, type Pantry, type QueueEntry, type WasteGoal } from './pantry';
import { WasteSection } from './WasteSection';
import { formatCost } from './waste';

const storageKey = 'pantrypilot.inventory.v1';
const empty: Pantry = { items: [], history: [] };
const blank = { name: '', quantity: '1', unit: 'each', category: '', location: 'Pantry', expiresOn: '' };
const fields = [
  { key: 'name', label: 'Name', type: 'text', required: true },
  { key: 'quantity', label: 'Quantity', type: 'number', required: true },
  { key: 'unit', label: 'Unit', type: 'text', required: true },
  { key: 'category', label: 'Category (optional)', type: 'text', required: false },
  { key: 'location', label: 'Location', type: 'text', required: true },
  { key: 'expiresOn', label: 'Best by (optional)', type: 'date', required: false },
] as const;

function load(): { pantry: Pantry; error: string } {
  try {
    const raw = localStorage.getItem(storageKey);
    if (!raw) return { pantry: empty, error: '' };
    const data = JSON.parse(raw);
    if (!isPantry(data)) throw new Error();
    return { pantry: data, error: '' };
  } catch {
    return { pantry: empty, error: 'Saved pantry could not be loaded. Reload after checking browser storage; changes are disabled to protect saved data.' };
  }
}

function App() {
  const [initial] = useState(load);
  const [pantry, setPantry] = useState(initial.pantry);
  const [error, setError] = useState(initial.error);
  const [form, setForm] = useState(blank);
  const [editing, setEditing] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [amounts, setAmounts] = useState<Record<string, string>>({});
  const [action, setAction] = useState<StockAction | null>(null);
  const [today, setToday] = useState(() => localDate(new Date()));

  // Re-check the date every minute so statuses and snoozes roll over at midnight
  // without a reload. Setting the same string again does not re-render.
  useEffect(() => {
    const timer = setInterval(() => setToday(localDate(new Date())), 60_000);
    return () => clearInterval(timer);
  }, []);

  const newId = () => createId(crypto);

  // Pass wasteGoal as null to remove the goal; leaving it out keeps the current one.
  function commit(items: Item[], text: string, discards = pantry.discards, wasteGoal: WasteGoal | null | undefined = pantry.wasteGoal) {
    if (initial.error) return false;
    const next: Pantry = { items, history: [{ id: newId(), text, time: new Date().toISOString() }, ...pantry.history],
      ...(discards && { discards }), ...(wasteGoal && { wasteGoal }) };
    try {
      localStorage.setItem(storageKey, JSON.stringify(next));
      setPantry(next);
      setError('');
      return true;
    } catch {
      setError('Could not save changes. Check available browser storage and try again.');
      return false;
    }
  }

  function save(event: FormEvent) {
    event.preventDefault();
    const quantity = Number(form.quantity);
    if (!form.name.trim() || !form.unit.trim() || !form.location.trim()
      || !form.quantity.trim() || !Number.isFinite(quantity) || quantity < 0) {
      setError('Enter a name, unit, location, and a quantity of zero or more.');
      return;
    }
    const expiresOn = form.expiresOn.trim();
    if (expiresOn && !isCalendarDate(expiresOn)) {
      setError('Enter a valid best-by date, or leave it blank.');
      return;
    }
    // A snooze carries over an edit unless the best-by date itself changed.
    const previous = pantry.items.find(i => i.id === editing);
    const snoozedUntil = previous?.expiresOn === expiresOn ? previous?.snoozedUntil : undefined;
    const item: Item = { id: editing ?? newId(), name: form.name.trim(), quantity,
      unit: form.unit.trim(), category: form.category.trim(), location: form.location.trim(),
      ...(expiresOn && { expiresOn }), ...(snoozedUntil && { snoozedUntil }) };
    const items = editing ? pantry.items.map(i => i.id === editing ? item : i) : [...pantry.items, item];
    if (commit(items, `${editing ? 'Updated' : 'Added'} ${item.name}: ${quantity} ${item.unit}`)) {
      setEditing(null);
      setForm(blank);
    }
  }

  function consume(item: Item, raw: string) {
    const result = checkConsumption(raw, item);
    if (!result.ok) {
      setError(result.error);
      return false;
    }
    const quantity = result.remaining;
    if (!commit(pantry.items.map(i => i.id === item.id ? { ...i, quantity } : i),
      `Consumed ${result.amount} ${item.unit} of ${item.name}`)) return false;
    setAmounts(current => ({ ...current, [item.id]: '1' }));
    return true;
  }

  function snooze(item: Item) {
    const snoozedUntil = addDays(today, snoozeDays);
    if (commit(pantry.items.map(i => i.id === item.id ? { ...i, snoozedUntil } : i),
      `Snoozed ${item.name} until ${snoozedUntil}`) && action?.id === item.id) setAction(null);
  }

  function discard(item: Item, raw: string, reason: DiscardReason, rawCost: string) {
    const result = checkDiscard(raw, item);
    const costResult = checkCost(rawCost);
    if (!result.ok || !costResult.ok) {
      setError(!result.ok ? result.error : !costResult.ok ? costResult.error : '');
      return false;
    }
    const quantity = result.remaining;
    const event: DiscardEvent = { id: newId(), itemId: item.id, itemName: item.name, quantity: result.amount,
      unit: item.unit, category: item.category, reason, time: new Date().toISOString(),
      ...(costResult.cost !== undefined && { cost: costResult.cost }) };
    return commit(pantry.items.map(i => i.id === item.id ? { ...i, quantity } : i),
      `Discarded ${result.amount} ${item.unit} of ${item.name} (${discardReasons[reason]})`, [event, ...pantry.discards ?? []]);
  }

  function saveGoal(monthlyLimit: number | null) {
    if (monthlyLimit === null) return commit(pantry.items, 'Removed the monthly waste goal', pantry.discards, null);
    return commit(pantry.items, `Set the monthly waste goal to ${formatCost(monthlyLimit)}`, pantry.discards, { monthlyLimit });
  }

  function submitAction(event: FormEvent, item: Item) {
    event.preventDefault();
    if (!action) return;
    const done = action.mode === 'consume' ? consume(item, action.amount)
      : discard(item, action.amount, action.reason, action.cost);
    if (done) setAction(null);
  }

  function adjust(item: Item, delta: number) {
    const quantity = roundQuantity(item.quantity + delta);
    if (quantity < 0 || !Number.isFinite(quantity)) return;
    commit(pantry.items.map(i => i.id === item.id ? { ...i, quantity } : i),
      `${delta < 0 ? 'Consumed' : 'Restored'} 1 ${item.unit} of ${item.name}`);
  }

  const queue = buildQueue(pantry.items, today);
  const queued = queueOrder.flatMap(status => queue.groups[status]);
  const locked = (item: Item) => Boolean(initial.error) || editing === item.id;
  const visible = pantry.items.filter(i => `${i.name} ${i.category} ${i.location}`.toLowerCase().includes(query.toLowerCase()));
  return <main>
    <header><p className="eyebrow">PANTRYPILOT / TEAM 20</p><h1>Your pantry, in view.</h1>
      <p>Keep track of what you have and what you use.</p><small>Starter version · Saved in this browser only</small></header>
    {error && <p role="alert" className="error">{error}</p>}
    <section aria-labelledby="queue-heading">
      <h2 id="queue-heading">Action queue <span>{queued.length}</span></h2>
      {queued.length === 0 ? <p className="empty">Nothing needs attention right now.</p> :
        queueOrder.filter(status => queue.groups[status].length).map(status => <div key={status} className="queue-group">
          <h3><span className={`status status-${status}`}>{statusLabels[status]}</span> {queue.groups[status].length}</h3>
          <ul className="queue">{queue.groups[status].map(entry => <QueueRow key={entry.item.id} entry={entry}
            action={action?.id === entry.item.id && action.where === 'queue' ? action : null} locked={locked(entry.item)} setAction={setAction}
            onSnooze={() => snooze(entry.item)} onSubmit={event => submitAction(event, entry.item)} />)}</ul>
        </div>)}
      {(queue.stable > 0 || queue.snoozed > 0) && <small>
        {[queue.stable > 0 && `${queue.stable} stable`, queue.snoozed > 0 && `${queue.snoozed} snoozed until tomorrow`]
          .filter(Boolean).join(' · ')}
      </small>}
    </section>
    <section aria-labelledby="item-heading">
      <h2 id="item-heading">{editing ? 'Edit item' : 'Add a pantry item'}</h2>
      <form onSubmit={save}>
        <fieldset disabled={Boolean(initial.error)}>
          {fields.map(({ key, label, type, required }) => <label key={key}>
            {label}
            <input name={key} type={type} min={key === 'quantity' ? 0 : undefined}
              step={key === 'quantity' ? 'any' : undefined} required={required} value={form[key]}
              onChange={e => setForm({ ...form, [key]: e.target.value })} />
          </label>)}
          <button type="submit">{editing ? 'Save changes' : 'Add item'}</button>
          {editing && <button type="button" className="secondary" onClick={() => { setEditing(null); setForm(blank); }}>Cancel</button>}
        </fieldset>
      </form>
    </section>
    <section aria-labelledby="inventory-heading">
      <div className="section-heading"><h2 id="inventory-heading">Inventory <span>{pantry.items.length}</span></h2>
        <label>Search pantry<input type="search" placeholder="Name, category, or location" value={query} onChange={e => setQuery(e.target.value)} /></label></div>
      {visible.length === 0 ? <p className="empty">{pantry.items.length ? 'No matching items.' : 'Your pantry is empty. Add your first item above.'}</p> :
        <ul className="inventory">{visible.map(item => <li key={item.id}>
        <div><h3>{item.name}</h3><p>{item.category || 'Uncategorized'} · {item.location}</p>
          <Expiry item={item} today={today} />
          {editing === item.id && <p className="editing-note">Editing. Save or cancel to consume or restore.</p>}</div>
          <strong>{item.quantity} {item.unit}</strong>
          {action?.id === item.id && action.where === 'inventory' && !locked(item)
            ? <ActionForm item={item} action={action} setAction={setAction} onSubmit={event => submitAction(event, item)} />
            : <div className="actions">
            <form className="consume-form" onSubmit={event => { event.preventDefault(); consume(item, amounts[item.id] ?? '1'); }}>
              <label>Amount ({item.unit})
                <input className="consume-amount" inputMode="decimal" aria-label={`Amount to consume for ${item.name}`}
                  value={amounts[item.id] ?? '1'} disabled={item.quantity === 0 || Boolean(initial.error) || editing === item.id}
                  onChange={event => setAmounts(current => ({ ...current, [item.id]: event.target.value }))} />
              </label>
                <button className="secondary" type="submit" disabled={item.quantity === 0 || Boolean(initial.error) || editing === item.id}
                aria-label={`Consume ${item.name}`}>Consume</button>
            </form>
            <button className="secondary" onClick={() => adjust(item, 1)} disabled={editing === item.id}
              aria-label={`Restore 1 ${item.unit} of ${item.name}`}>Restore 1</button>
            <button className="secondary" onClick={() => { setEditing(item.id); setForm({ ...item, quantity: String(item.quantity), expiresOn: item.expiresOn ?? '' }); }} aria-label={`Edit ${item.name}`}>Edit</button>
            <button className="secondary" onClick={() => {
              if (window.confirm(`Remove ${item.name} from the pantry?`) && commit(pantry.items.filter(i => i.id !== item.id), `Removed ${item.name}`) && editing === item.id) {
                setEditing(null); setForm(blank);
              }
            }} aria-label={`Remove ${item.name}`}>Remove</button>
            <button className="secondary" disabled={item.quantity === 0 || locked(item)} aria-label={`Discard from inventory: ${item.name}`}
              onClick={() => setAction(openAction(item, 'discard', 'inventory'))}>Discard…</button>
          </div>}
        </li>)}</ul>}
      <small>Enter an amount to consume in the item’s unit. Restore adds one unit.</small>
    </section>
    <WasteSection discards={pantry.discards ?? []} goal={pantry.wasteGoal} today={today} disabled={Boolean(initial.error)}
      onSaveGoal={saveGoal} onError={setError} />
    <section aria-labelledby="activity-heading"><h2 id="activity-heading">Activity</h2>
      {pantry.history.length ? <ul className="history">{pantry.history.map(entry => <li key={entry.id}>
        <span>{entry.text}</span><time dateTime={entry.time}>{new Date(entry.time).toLocaleString()}</time>
      </li>)}</ul> : <p className="empty">Your inventory changes will appear here.</p>}
    </section>
  </main>;
}

// A consume or discard being entered for one item, from the queue or the inventory list.
// Only one can be open at a time, so the form's labels stay unique on the page.
type StockAction = {
  id: string; where: 'queue' | 'inventory'; mode: 'consume' | 'discard';
  amount: string; reason: DiscardReason; cost: string;
};

const openAction = (item: Item, mode: StockAction['mode'], where: StockAction['where']): StockAction =>
  ({ id: item.id, where, mode, amount: mode === 'discard' ? String(item.quantity) : '1', reason: 'expired', cost: '' });

// Inline form for the amount, plus the reason and estimated cost for a discard.
function ActionForm({ item, action, setAction, onSubmit }: {
  item: Item; action: StockAction; setAction: (action: StockAction | null) => void; onSubmit: (event: FormEvent) => void;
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
    {action && !locked ? <ActionForm item={item} action={action} setAction={setAction} onSubmit={onSubmit} /> : <div className="actions">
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
  const status = triage(item, today);
  if (!item.expiresOn || status === 'undated') return null;
  return <p className="expiry">
    <span className={`status status-${status}`}>{statusLabels[status]}</span>
    {' '}{describeDaysLeft(daysUntil(item.expiresOn, today))} · Best by <time dateTime={item.expiresOn}>{item.expiresOn}</time>
  </p>;
}

const localDemo = import.meta.env.DEV && import.meta.env.VITE_LOCAL_DEMO === 'true'
  && new URLSearchParams(location.search).get('mode') !== 'account';
createRoot(document.getElementById('root')!).render(localDemo ? <App /> : <AccountGate><ServerPantry /></AccountGate>);
