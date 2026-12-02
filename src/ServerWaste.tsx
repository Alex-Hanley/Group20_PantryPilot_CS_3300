import { useEffect, useState } from 'react';
import { api, errorMessage } from './api';
import { noFilter, wasteCsv, type GoalProgress, type WasteFilter } from './waste';
import { download, GoalPanel, WasteReport } from './WasteSection';
import { toWasteSummary, viewerZone, wasteQuery, type ServerWasteSummary } from './serverWasteData';

// GET/PUT /api/waste/goal: both are null when the household has no goal.
type ServerGoal = { monthlyLimit: number | null; progress: GoalProgress | null };

// The household's waste, summarized by the server: the monthly goal, then the filtered
// summary, which can be exported as CSV. revision changes after every inventory change, so
// a new discard shows up here without a reload. onChange reloads the rest of the pantry
// (for the activity entry) after the goal changes.
export function ServerWaste({ revision, today, onChange }: { revision: number; today: string; onChange: () => void }) {
  const [filter, setFilter] = useState<WasteFilter>(noFilter);
  const [data, setData] = useState<ServerWasteSummary | null>(null);
  const [goal, setGoal] = useState<ServerGoal | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    let active = true;
    api<ServerWasteSummary>(wasteQuery(filter, viewerZone()))
      .then(summary => {
        if (!active) return;
        if (!summary || !Array.isArray(summary.events)) { setError('The waste summary could not be read. Refresh to try again.'); return; }
        setData(summary); setError('');
      })
      .catch(reason => { if (active) setError(errorMessage(reason)); });
    return () => { active = false; };
  }, [filter, revision]);

  // The goal's month and progress depend on today's date, so reload it when the date changes.
  useEffect(() => {
    let active = true;
    api<ServerGoal>(`/waste/goal?zone=${encodeURIComponent(viewerZone())}`)
      .then(value => { if (active) setGoal(value); })
      .catch(reason => { if (active) setError(errorMessage(reason)); });
    return () => { active = false; };
  }, [revision, today]);

  // Returns whether the goal was saved, so the form knows whether to close.
  async function saveGoal(monthlyLimit: number | null) {
    setSaving(true); setError('');
    const path = `/waste/goal?zone=${encodeURIComponent(viewerZone())}`;
    try {
      if (monthlyLimit === null) {
        await api(path, 'DELETE');
        setGoal({ monthlyLimit: null, progress: null });
      } else {
        setGoal(await api<ServerGoal>(path, 'PUT', { monthlyLimit }));
      }
      onChange();
      return true;
    } catch (reason) {
      setError(errorMessage(reason));
      return false;
    } finally { setSaving(false); }
  }

  const summary = data && toWasteSummary(data);
  return <section aria-labelledby="waste-heading">
    <h2 id="waste-heading">Waste</h2>
    {error && <p role="alert" className="error">{error}</p>}
    {goal && <GoalPanel limit={goal.monthlyLimit ?? undefined} progress={goal.progress ?? undefined} disabled={saving}
      onSaveGoal={saveGoal} onError={setError} />}
    {data === null || summary === null ? !error && <p role="status">Loading waste…</p>
      : data.recorded === 0 ? <p className="empty">Discarded food will appear here. Use Discard in the queue or inventory to record it.</p>
      : <WasteReport summary={summary} categories={data.categories} filter={filter} setFilter={setFilter}
        onExport={() => download(`pantrypilot-waste-${today}.csv`, wasteCsv(summary, filter))} />}
  </section>;
}
