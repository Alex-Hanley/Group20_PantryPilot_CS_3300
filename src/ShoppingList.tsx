import { useEffect, useState, type FormEvent } from 'react';
import { api, errorMessage } from './api';

type Line = {
  id: string; name: string; quantity: number; unit: string; source: 'plan' | 'extra';
  conversionIssue: string | null; position: number;
};
type List = { id: string; submissionId: string | null; lines: Line[] };
const blank = { name: '', quantity: '1', unit: '' };

// The household shopping list. It stays closed until asked for, so the inventory
// screen does not depend on this request.
export function ShoppingList() {
  const [list, setList] = useState<List | null>(null);
  const [draft, setDraft] = useState(blank);
  const [skipped, setSkipped] = useState<string[]>([]);
  const [submissionId] = useState(() => globalThis.crypto?.randomUUID?.() ?? `purchase-${Date.now()}`);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(true);

  async function load() {
    const current = await api<List | undefined>('/shopping-lists');
    setList(current?.id ? current : null);
  }

  useEffect(() => {
    let active = true;
    load().catch(reason => { if (active) setError(errorMessage(reason)); })
      .finally(() => { if (active) setBusy(false); });
    return () => { active = false; };
  }, []);

  async function addExtra(event: FormEvent) {
    event.preventDefault();
    const quantity = Number(draft.quantity);
    if (!draft.name.trim() || !draft.unit.trim() || !Number.isFinite(quantity) || quantity <= 0) {
      setError('Enter a name, a unit, and a quantity greater than zero.');
      return;
    }
    const body = { name: draft.name.trim(), quantity, unit: draft.unit.trim() };
    setBusy(true); setError('');
    try {
      if (list) await api(`/shopping-lists/${list.id}/lines`, 'POST', body);
      else setList(await api<List>('/shopping-lists', 'POST', { extras: [body] }));
      if (list) await load();
      setDraft(blank);
    } catch (reason) {
      setError(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  }

  async function purchase() {
    if (!list) return;
    const lineIds = list.lines.filter(line => !skipped.includes(line.id)).map(line => line.id);
    if (lineIds.length === 0) {
      setError('Choose at least one line to purchase.');
      return;
    }
    setBusy(true); setError('');
    try {
      setList(await api<List>(`/shopping-lists/${list.id}/purchase`, 'POST', { submissionId, lineIds }));
    } catch (reason) {
      setError(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  }

  return <section>
    <h2>Shopping list</h2>
    {error && <p role="alert" className="error">{error}</p>}
    {busy && <p role="status">Loading shopping list…</p>}
    {!busy && (!list || list.lines.length === 0) && <p>Nothing to buy yet. Add an extra item, or reconcile a meal plan.</p>}
    {list?.submissionId && <p>This list was purchased.</p>}
    {list && list.lines.length > 0 && <ul className="inventory">{list.lines.map(line => <li key={line.id}>
      <label>
        <input type="checkbox" aria-label={`Buy ${line.name}`} checked={!skipped.includes(line.id)} disabled={list.submissionId != null}
          onChange={event => setSkipped(current => event.target.checked ? current.filter(id => id !== line.id) : [...current, line.id])} />
      </label>
      <div>
        <h3>{line.quantity} {line.unit} {line.name}</h3>
        <p>{line.source === 'extra' ? 'Added by hand' : 'From the meal plan'}</p>
        {line.conversionIssue && <p role="alert">{line.conversionIssue}</p>}
      </div>
    </li>)}</ul>}
    {list && list.lines.length > 0 && !list.submissionId && <button type="button" onClick={() => void purchase()} disabled={busy}>Mark purchased</button>}
    <form onSubmit={event => void addExtra(event)}><fieldset disabled={busy}>
      <label>Extra item<input aria-label="Extra item" value={draft.name} onChange={event => setDraft({ ...draft, name: event.target.value })} required /></label>
      <label>Quantity<input aria-label="Extra quantity" type="number" min="0.000001" step="0.000001" value={draft.quantity} onChange={event => setDraft({ ...draft, quantity: event.target.value })} required /></label>
      <label>Unit<input aria-label="Extra unit" value={draft.unit} onChange={event => setDraft({ ...draft, unit: event.target.value })} required /></label>
      <button>Add extra item</button>
    </fieldset></form>
  </section>;
}
