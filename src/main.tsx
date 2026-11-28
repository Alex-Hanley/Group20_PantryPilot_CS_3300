import { useState, type FormEvent } from 'react';
import { createRoot } from 'react-dom/client';
import './style.css';
import { checkConsumption, createId, daysUntil, describeDaysLeft, isCalendarDate, isPantry, localDate, roundQuantity,
  statusLabels, triage, type Item, type Pantry } from './pantry';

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

  const newId = () => createId(crypto);

  function commit(items: Item[], text: string) {
    if (initial.error) return false;
    const next = { items, history: [{ id: newId(), text, time: new Date().toISOString() }, ...pantry.history] };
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
    const item: Item = { id: editing ?? newId(), name: form.name.trim(), quantity,
      unit: form.unit.trim(), category: form.category.trim(), location: form.location.trim(),
      ...(expiresOn && { expiresOn }) };
    const items = editing ? pantry.items.map(i => i.id === editing ? item : i) : [...pantry.items, item];
    if (commit(items, `${editing ? 'Updated' : 'Added'} ${item.name}: ${quantity} ${item.unit}`)) {
      setEditing(null);
      setForm(blank);
    }
  }

  function consume(item: Item) {
    const result = checkConsumption(amounts[item.id] ?? '1', item);
    if (!result.ok) {
      setError(result.error);
      return;
    }
    const quantity = result.remaining;
    if (commit(pantry.items.map(i => i.id === item.id ? { ...i, quantity } : i),
      `Consumed ${result.amount} ${item.unit} of ${item.name}`)) {
      setAmounts(current => ({ ...current, [item.id]: '1' }));
    }
  }

  function adjust(item: Item, delta: number) {
    const quantity = roundQuantity(item.quantity + delta);
    if (quantity < 0 || !Number.isFinite(quantity)) return;
    commit(pantry.items.map(i => i.id === item.id ? { ...i, quantity } : i),
      `${delta < 0 ? 'Consumed' : 'Restored'} 1 ${item.unit} of ${item.name}`);
  }

  const today = localDate(new Date());
  const visible = pantry.items.filter(i => `${i.name} ${i.category} ${i.location}`.toLowerCase().includes(query.toLowerCase()));
  return <main>
    <header><p className="eyebrow">PANTRYPILOT / TEAM 20</p><h1>Your pantry, in view.</h1>
      <p>Keep track of what you have and what you use.</p><small>Starter version · Saved in this browser only</small></header>
    {error && <p role="alert" className="error">{error}</p>}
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
          <div className="actions">
            <form className="consume-form" onSubmit={event => { event.preventDefault(); consume(item); }}>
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
          </div>
        </li>)}</ul>}
      <small>Enter an amount to consume in the item’s unit. Restore adds one unit.</small>
    </section>
    <section aria-labelledby="activity-heading"><h2 id="activity-heading">Activity</h2>
      {pantry.history.length ? <ul className="history">{pantry.history.map(entry => <li key={entry.id}>
        <span>{entry.text}</span><time dateTime={entry.time}>{new Date(entry.time).toLocaleString()}</time>
      </li>)}</ul> : <p className="empty">Your inventory changes will appear here.</p>}
    </section>
  </main>;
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

createRoot(document.getElementById('root')!).render(<App />);
