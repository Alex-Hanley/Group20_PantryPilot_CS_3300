import { useEffect, useState, type FormEvent } from 'react';
import { api, errorMessage, type CreatedInvite, type HouseholdDetails, type InviteSummary, type User } from './api';

export function HouseholdManagement({ user, onUserChange }: { user: User; onUserChange: (user: User) => void }) {
  const [details, setDetails] = useState<HouseholdDetails | null>(null);
  const [invites, setInvites] = useState<InviteSummary[]>([]);
  const [newInvite, setNewInvite] = useState<CreatedInvite | null>(null);
  const [joinCode, setJoinCode] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function refresh() {
    if (!user.household) return;
    const next = await api<HouseholdDetails>('/households/current');
    setDetails({ ...next, members: next.members ?? [] });
    if (next.role === 'OWNER') setInvites(await api<InviteSummary[]>('/households/current/invites'));
  }

  useEffect(() => {
    let active = true;
    if (user.household) {
      refresh().catch(reason => { if (active) setError(errorMessage(reason)); });
    }
    return () => { active = false; };
  }, [user.id, user.household?.id, user.household?.role]);

  async function run(action: () => Promise<void>) {
    setBusy(true); setError('');
    try { await action(); }
    catch (reason) { setError(errorMessage(reason)); }
    finally { setBusy(false); }
  }

  async function join(event: FormEvent) {
    event.preventDefault();
    await run(async () => {
      const household = await api<User['household']>('/households/join', 'POST', { code: joinCode.trim() });
      const next = await api<User>('/auth/me');
      onUserChange(next);
      setJoinCode('');
      setDetails(household ? { ...household, members: [] } : null);
    });
  }

  async function createInvite() {
    await run(async () => {
      const created = await api<CreatedInvite>('/households/current/invites', 'POST', { expiresInHours: 72 });
      setNewInvite(created);
      await refresh();
    });
  }

  async function revokeInvite(id: string) {
    if (!window.confirm('Revoke this invite? Anyone with the code will no longer be able to use it.')) return;
    await run(async () => {
      await api(`/households/current/invites/${id}`, 'DELETE');
      await refresh();
    });
  }

  async function removeMember(userId: string, displayName: string) {
    if (!window.confirm(`Remove ${displayName} from this household?`)) return;
    await run(async () => { await api(`/households/current/members/${userId}`, 'DELETE'); await refresh(); });
  }

  async function transfer(userId: string, displayName: string) {
    if (!window.confirm(`Transfer household ownership to ${displayName}? You will become a member.`)) return;
    await run(async () => {
      await api('/households/current/members/transfer-ownership', 'POST', { memberId: userId });
      const next = await api<User>('/auth/me');
      onUserChange(next);
    });
  }

  if (!user.household) return <main><section aria-labelledby="join-heading">
    <h1 id="join-heading">Join a household</h1>
    <p>Use an invite code from a household owner, or create a new household below.</p>
    {error && <p role="alert" className="error">{error}</p>}
    <form onSubmit={join}><fieldset disabled={busy}>
      <label>Invite code<input name="code" required maxLength={64} value={joinCode}
        onChange={event => setJoinCode(event.target.value)} autoComplete="off" /></label>
      <button type="submit">{busy ? 'Joining…' : 'Join household'}</button>
    </fieldset></form>
  </section></main>;

  const owner = user.household.role === 'OWNER';
  return <section className="household-management" aria-labelledby="household-heading">
    <div className="section-heading"><div><h2 id="household-heading">Household</h2>
      <p className="household-subtitle">{details?.name ?? user.household.name} · {owner ? 'Owner' : 'Member'}</p></div>
      <button className="secondary" disabled={busy} onClick={() => void run(refresh)}>Refresh household</button>
    </div>
    {error && <p role="alert" className="error">{error}</p>}
    {owner && <div className="household-invites"><h3>Invite someone</h3>
      <p className="hint">Invite codes expire after 72 hours and are shown only once when created.</p>
      <button disabled={busy} onClick={() => void createInvite()}>Create invite code</button>
      {newInvite && <div className="invite-created" role="status"><strong>New invite code</strong>
        <code>{newInvite.code}</code><small>Expires {new Date(newInvite.expiresAt).toLocaleString()} · Copy it now; it will not be shown again.</small>
        <button className="secondary" onClick={() => setNewInvite(null)}>Dismiss</button>
      </div>}
      {invites.length > 0 && <ul className="invite-list">{invites.map(invite => <li key={invite.id}>
        <span>Expires {new Date(invite.expiresAt).toLocaleString()}</span>
        <button className="secondary" disabled={busy} onClick={() => void revokeInvite(invite.id)}>Revoke</button>
      </li>)}</ul>}
    </div>}
    <div className="household-members"><h3>Members</h3>
      {details?.members.length ? <ul>{details.members.map(member => <li key={member.userId}>
        <span><strong>{member.displayName}</strong> <small>{member.role === 'OWNER' ? 'Owner' : 'Member'}</small></span>
        {owner && member.role !== 'OWNER' && <span className="actions">
          <button className="secondary" disabled={busy} onClick={() => void transfer(member.userId, member.displayName)}>Transfer ownership</button>
          <button className="secondary" disabled={busy} onClick={() => void removeMember(member.userId, member.displayName)}>Remove</button>
        </span>}
      </li>)}</ul> : <p className="empty">No members found. Refresh to try again.</p>}
    </div>
  </section>;
}