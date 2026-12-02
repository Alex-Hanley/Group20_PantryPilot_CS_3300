import { useEffect, useState, type FormEvent } from 'react';
import { api, ApiError, errorMessage } from './api';
import { blankForm, buildRequest, describeAttempts, describeViolation, formatIngredient, formFromRequest, limits,
  mealTypeLabels, mealTypes, summarizeRequest, type MealPlan, type MealPlanStatus, type PlanForm, type Proposal,
  type SavedMealPlan } from './mealPlan';

type Filter = 'ALL' | MealPlanStatus;
const filterLabels: Record<Filter, string> = { ALL: 'All plans', DRAFT: 'Drafts', APPROVED: 'Approved' };
const when = (time: string) => new Date(time).toLocaleString();

// AI meal planning (MMF 3): set constraints, review the proposal or why it failed validation,
// approve or discard drafts, and browse the household's saved plans.
export function MealPlanner() {
  const [form, setForm] = useState<PlanForm>(blankForm);
  const [formErrors, setFormErrors] = useState<string[]>([]);
  const [plans, setPlans] = useState<SavedMealPlan[]>([]);
  const [filter, setFilter] = useState<Filter>('ALL');
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [proposal, setProposal] = useState<Proposal | null>(null);
  const [confirmDiscard, setConfirmDiscard] = useState(false);
  const [busy, setBusy] = useState<'loading' | 'proposing' | 'saving' | ''>('loading');
  const [error, setError] = useState('');

  useEffect(() => {
    let active = true;
    api<SavedMealPlan[]>('/meal-plans')
      .then(list => { if (active) setPlans(list); })
      .catch(reason => { if (active) setError(errorMessage(reason)); })
      .finally(() => { if (active) setBusy(''); });
    return () => { active = false; };
  }, []);

  async function reload() {
    setBusy('loading'); setError('');
    try { setPlans(await api<SavedMealPlan[]>('/meal-plans')); }
    catch (reason) { setError(errorMessage(reason)); }
    finally { setBusy(''); }
  }

  function select(id: string | null) { setSelectedId(id); setConfirmDiscard(false); }

  async function propose(event: FormEvent) {
    event.preventDefault();
    const built = buildRequest(form);
    if ('errors' in built) { setFormErrors(built.errors); return; }
    setFormErrors([]); setError(''); setProposal(null); select(null); setBusy('proposing');
    try {
      const result = await api<Proposal>('/meal-plans/proposals', 'POST', built.request);
      setProposal(result);
      const draft = result.draft;
      if (draft) { setPlans(list => [draft, ...list]); setFilter('ALL'); select(draft.id); }
    } catch (reason) { setError(errorMessage(reason)); }
    finally { setBusy(''); }
  }

  // Approve and discard update the list in place; a conflict reloads it so the user sees why.
  async function change(plan: SavedMealPlan, action: 'approve' | 'discard') {
    setBusy('saving'); setError('');
    try {
      if (action === 'approve') {
        const approved = await api<SavedMealPlan>(`/meal-plans/${plan.id}/approve`, 'POST', { version: plan.version });
        setPlans(list => list.map(item => item.id === approved.id ? approved : item));
      } else {
        await api(`/meal-plans/${plan.id}`, 'DELETE');
        setPlans(list => list.filter(item => item.id !== plan.id));
        select(null);
      }
      setProposal(null); setConfirmDiscard(false);
    } catch (reason) {
      setError(errorMessage(reason));
      if (reason instanceof ApiError && (reason.status === 409 || reason.status === 404)) {
        try { setPlans(await api<SavedMealPlan[]>('/meal-plans')); } catch { /* The error above already explains the failure. */ }
      }
    } finally { setBusy(''); }
  }

  function toggleMeal(type: typeof mealTypes[number], checked: boolean) {
    setForm({ ...form, mealTypes: checked ? [...form.mealTypes, type] : form.mealTypes.filter(value => value !== type) });
  }

  const shown = plans.filter(plan => filter === 'ALL' || plan.status === filter);
  const selected = plans.find(plan => plan.id === selectedId) ?? null;
  const locked = busy !== '';

  return <main>
    <header><h1>Meal plans</h1>
      <p>Ask the AI for five days of meals. Every plan is checked against your constraints, and only plans you approve can be used for a shopping list.</p>
    </header>
    {error && <p role="alert" className="error">{error}</p>}

    <section><h2>Plan constraints</h2>
      <form onSubmit={propose} noValidate><fieldset disabled={locked}>
        <label>Servings per meal<input name="servings" type="number" inputMode="numeric" min={limits.servings[0]} max={limits.servings[1]}
          value={form.servings} onChange={event => setForm({ ...form, servings: event.target.value })} /></label>
        <label>Maximum prep time (minutes)<input name="maxPrepMinutes" type="number" inputMode="numeric" min={limits.prepMinutes[0]}
          max={limits.prepMinutes[1]} value={form.maxPrepMinutes} onChange={event => setForm({ ...form, maxPrepMinutes: event.target.value })} /></label>
        <fieldset className="checks"><legend>Meals each day</legend>
          {mealTypes.map(type => <label key={type}><input type="checkbox" checked={form.mealTypes.includes(type)}
            onChange={event => toggleMeal(type, event.target.checked)} />{mealTypeLabels[type]}</label>)}
        </fieldset>
        <label className="wide">Foods to avoid (comma separated, optional)<input name="exclusions" placeholder="peanut, shellfish, dairy"
          value={form.exclusions} onChange={event => setForm({ ...form, exclusions: event.target.value })} /></label>
        <label className="wide">Preferred cuisines (comma separated, optional)<input name="cuisines" placeholder="Italian, Thai"
          value={form.cuisines} onChange={event => setForm({ ...form, cuisines: event.target.value })} /></label>
        <button type="submit">{busy === 'proposing' ? 'Planning…' : 'Propose a plan'}</button>
      </fieldset></form>
      {formErrors.length > 0 && <ul role="alert" className="error plan-errors">{formErrors.map(text => <li key={text}>{text}</li>)}</ul>}
      {busy === 'proposing' && <p role="status">Asking the AI for a five-day plan and checking it. This can take up to a minute.</p>}
    </section>

    {proposal?.status === 'INVALID' && <section aria-labelledby="rejected-heading"><h2 id="rejected-heading">No plan met your constraints</h2>
      <p>{describeAttempts(proposal.attempts)} Nothing was saved.</p>
      <ul className="violations">{proposal.violations.map((violation, index) => <li key={index}>{describeViolation(violation)}</li>)}</ul>
      <p className="hint">Try loosening a constraint, such as allowing more prep time or fewer excluded foods, and propose again.</p>
    </section>}

    <section><div className="section-heading"><h2>Saved plans</h2>
      <label>Show<select value={filter} onChange={event => setFilter(event.target.value as Filter)}>
        {Object.entries(filterLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
      </select></label></div>
      <button className="secondary" disabled={locked} onClick={reload}>Refresh plans</button>
      {busy === 'loading' && <p role="status">Loading…</p>}
      <ul className="plans">{shown.map(plan => <li key={plan.id} className={plan.id === selectedId ? 'selected' : undefined}>
        <div><h3><span className={`status plan-${plan.status.toLowerCase()}`}>{plan.status === 'APPROVED' ? 'Approved' : 'Draft'}</span>{' '}
          {summarizeRequest(plan.request)}</h3>
          <p>Drafted{plan.createdByName && ` by ${plan.createdByName}`} {when(plan.createdAt)}
            {plan.approvedAt && ` · Approved${plan.approvedByName ? ` by ${plan.approvedByName}` : ''} ${when(plan.approvedAt)}`}</p></div>
        <button className="secondary" disabled={locked} aria-label={`View plan: ${summarizeRequest(plan.request)}`}
          onClick={() => select(plan.id === selectedId ? null : plan.id)}>{plan.id === selectedId ? 'Hide' : 'View'}</button>
      </li>)}</ul>
      {busy !== 'loading' && shown.length === 0 && <p className="empty">{plans.length === 0
        ? 'No saved plans yet. Propose one above; plans that pass every check are saved as drafts.' : `No ${filterLabels[filter].toLowerCase()}.`}</p>}
    </section>

    {selected && <section aria-labelledby="plan-heading"><div className="section-heading">
      <h2 id="plan-heading">{selected.status === 'APPROVED' ? 'Approved plan' : 'Draft plan'}</h2>
      <div className="actions">
        <button className="secondary" disabled={locked} onClick={() => { setForm(formFromRequest(selected.request)); setFormErrors([]); }}>Reuse constraints</button>
        {selected.status === 'DRAFT' && (confirmDiscard ? <>
          <button className="secondary" disabled={locked} onClick={() => change(selected, 'discard')}>Confirm discard</button>
          <button className="secondary" disabled={locked} onClick={() => setConfirmDiscard(false)}>Keep draft</button>
        </> : <>
          <button className="secondary" disabled={locked} onClick={() => setConfirmDiscard(true)}>Discard draft</button>
          <button disabled={locked} onClick={() => change(selected, 'approve')}>Approve plan</button>
        </>)}
      </div></div>
      <p>{summarizeRequest(selected.request)}</p>
      {proposal?.draft?.id === selected.id && <p className="hint">{describeAttempts(proposal.attempts)} Review it, then approve it to use it for shopping.</p>}
      {selected.status === 'APPROVED' && <p className="hint">This plan is approved and ready for the shopping list.</p>}
      <PlanDays plan={selected.plan} />
    </section>}
  </main>;
}

function PlanDays({ plan }: { plan: MealPlan }) {
  return <div className="plan-days">{plan.days.map(day => <article key={day.day} className="plan-day">
    <h3>Day {day.day}</h3>
    {day.meals.map(meal => <div key={meal.mealType} className="meal">
      <h4>{mealTypeLabels[meal.mealType]}: {meal.recipe.name}</h4>
      <p>{meal.recipe.cuisine} · {meal.recipe.prepMinutes} min · {meal.recipe.servings} servings</p>
      <details><summary>Ingredients and steps</summary>
        <ul>{meal.recipe.ingredients.map((ingredient, index) => <li key={index}>{formatIngredient(ingredient)}</li>)}</ul>
        <ol>{meal.recipe.steps.map((step, index) => <li key={index}>{step}</li>)}</ol>
      </details>
    </div>)}
  </article>)}</div>;
}
