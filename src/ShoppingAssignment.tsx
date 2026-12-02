import { useState } from 'react';
import { api, errorMessage, type HouseholdMember } from './api';

export function ShoppingAssignment({ itemId, assignedUserId, members, onAssigned }: {
  itemId: string;
  assignedUserId: string | null;
  members: HouseholdMember[];
  onAssigned?: (userId: string | null) => void;
}) {
  const [value, setValue] = useState(assignedUserId ?? '');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function change(next: string) {
    setValue(next); setBusy(true); setError('');
    try {
      await api(`/shopping-items/${itemId}/assignment`, 'PUT', { userId: next || null });
      onAssigned?.(next || null);
    } catch (reason) {
      setValue(assignedUserId ?? '');
      setError(errorMessage(reason));
    } finally { setBusy(false); }
  }

  return <label className="shopping-assignment">Assigned to
    <select aria-label="Assigned to" value={value} disabled={busy} onChange={event => void change(event.target.value)}>
      <option value="">Unassigned</option>
      {members.map(member => <option key={member.userId} value={member.userId}>{member.displayName}</option>)}
    </select>
    {error && <small role="alert" className="error">{error}</small>}
  </label>;
}