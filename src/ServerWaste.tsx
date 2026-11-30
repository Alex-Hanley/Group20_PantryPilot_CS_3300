import { useEffect, useState } from 'react';
import { api, errorMessage } from './api';
import { noFilter, type WasteFilter } from './waste';
import { WasteReport } from './WasteSection';
import { toWasteSummary, viewerZone, wasteQuery, type ServerWasteSummary } from './serverWasteData';

// The household's waste, summarized by the server. revision changes after every inventory
// change, so a new discard shows up here without a reload.
export function ServerWaste({ revision }: { revision: number }) {
  const [filter, setFilter] = useState<WasteFilter>(noFilter);
  const [data, setData] = useState<ServerWasteSummary | null>(null);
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

  return <section aria-labelledby="waste-heading">
    <h2 id="waste-heading">Waste</h2>
    {error && <p role="alert" className="error">{error}</p>}
    {data === null ? !error && <p role="status">Loading waste…</p>
      : data.recorded === 0 ? <p className="empty">Discarded food will appear here. Use Discard in the queue or inventory to record it.</p>
      : <WasteReport summary={toWasteSummary(data)} categories={data.categories} filter={filter} setFilter={setFilter} />}
  </section>;
}
