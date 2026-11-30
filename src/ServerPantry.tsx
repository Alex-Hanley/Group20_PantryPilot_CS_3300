import { useEffect, useState, type FormEvent } from 'react';
import { api, ApiError, errorMessage } from './api';
import { ShoppingList } from './ShoppingList';

type Fields = { name: string; quantity: number; unit: string; category: string; location: string };
type Item = Fields & { id: string; version: number; updatedAt: string };
type Activity = { id: string; message: string; actorName: string | null; time: string };
const empty: Fields = { name: '', quantity: 0, unit: '', category: '', location: '' };

export function ServerPantry() {
  const [items, setItems] = useState<Item[]>([]);
  const [activity, setActivity] = useState<Activity[]>([]);
  const [draft, setDraft] = useState<Fields>(empty);
  const [editing, setEditing] = useState<Item | null>(null);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState('');
  const [conflict, setConflict] = useState(false);
  const [query, setQuery] = useState('');
  const [shopping, setShopping] = useState(false);
  async function refresh() {
    const [nextItems, nextActivity] = await Promise.all([api<Item[]>('/items'), api<Activity[]>('/activity')]);
    setItems(nextItems); setActivity(nextActivity);
  }
  useEffect(() => {
    let active = true;
    Promise.all([api<Item[]>('/items'), api<Activity[]>('/activity')])
      .then(([list, events]) => { if (active) { setItems(list); setActivity(events); } })
      .catch(reason => { if (active) setError(errorMessage(reason)); })
      .finally(() => { if (active) setBusy(false); });
    return () => { active = false; };
  }, []);

  async function mutate(path: string, method: string, body?: unknown, reset = false) {
    setBusy(true); setError('');
    try {
      await api(path, method, body);
      if (reset) { setDraft(empty); setEditing(null); setConflict(false); }
      try { await refresh(); }
      catch { setError('Change saved, but the latest inventory could not load. Refresh before making another change.'); }
    } catch (reason) {
      setError(errorMessage(reason));
      if (reason instanceof ApiError && reason.status === 409 && editing) setConflict(true);
    } finally { setBusy(false); }
  }
  async function reload() {
    setBusy(true); setError('');
    try { await refresh(); } catch (reason) { setError(errorMessage(reason)); }
    finally { setBusy(false); }
  }
  function submit(event: FormEvent) {
    event.preventDefault();
    void mutate(editing ? `/items/${editing.id}` : '/items', editing ? 'PUT' : 'POST',
      editing ? { item: draft, version: editing.version } : draft, true);
  }
  function cancel() { setEditing(null); setDraft(empty); setConflict(false); }
  return <main>
    <header><h1>Your household pantry</h1><p>Inventory and activity are shared with your household.</p>
      <button type="button" className="secondary" onClick={() => setShopping(open => !open)}>{shopping ? 'Hide shopping list' : 'Shopping list'}</button>
    </header>
    {error && <p role="alert" className="error">{error}</p>}
    <button className="secondary" disabled={busy} onClick={reload}>Refresh inventory</button>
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
        <button disabled={conflict}>{editing ? 'Save item' : 'Add item'}</button>
        {editing && <button type="button" className="secondary" onClick={cancel}>Cancel edit</button>}
      </fieldset></form>
    </section>
    <section><div className="section-heading"><h2>Inventory</h2><label>Search inventory<input value={query} onChange={event => setQuery(event.target.value)} /></label></div>
      {busy && <p role="status">Loading…</p>}
      <ul className="inventory">{items.filter(item => [item.name, item.category, item.location].some(value => value.toLowerCase().includes(query.toLowerCase()))).map(item => <li key={item.id}>
        <div><h3>{item.name}</h3><p>{item.quantity} {item.unit} · {item.location}{item.category && ` · ${item.category}`}</p></div>
        <div className="actions">
          <button disabled={busy || !!editing} className="secondary" onClick={() => { setEditing(item); setDraft({ name: item.name, quantity: item.quantity, unit: item.unit, category: item.category, location: item.location }); }}>Edit</button>
          <form className="consume-form" onSubmit={event => { event.preventDefault(); const amount = Number(new FormData(event.currentTarget).get('amount')); void mutate(`/items/${item.id}/consume`, 'POST', { amount }); }}>
            <label>Consume amount<input name="amount" aria-label={`Consume amount for ${item.name}`} type="number" min="0.000001" max={item.quantity} step="0.000001" defaultValue="1" required disabled={busy || !!editing} /></label>
            <button disabled={busy || !!editing || item.quantity === 0}>Consume</button>
          </form>
          <button disabled={busy || !!editing} className="secondary" onClick={() => mutate(`/items/${item.id}/restore`, 'POST', { amount: 1 })}>Restore 1</button>
          <button disabled={busy || !!editing} className="secondary" onClick={() => { if (window.confirm(`Remove ${item.name}?`)) void mutate(`/items/${item.id}`, 'DELETE'); }}>Remove</button>
        </div>
      </li>)}</ul>
      {!busy && items.length === 0 && <p>Your pantry is empty. Add your first item above.</p>}
    </section>
    <section><h2>Recent activity</h2><ul className="history">{activity.map(event => <li key={event.id}><span>{event.actorName && `${event.actorName}: `}{event.message}</span><time dateTime={event.time}>{new Date(event.time).toLocaleString()}</time></li>)}</ul></section>
    {shopping && <ShoppingList />}
  </main>;
}
