import { useEffect, useState, type FormEvent, type ReactNode } from 'react';
import { api, ApiError, errorMessage, type User } from './api';
import { HouseholdManagement } from './HouseholdManagement';
import { ThemeToggle } from './ThemeToggle';

export function AccountGate({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    let active = true;
    setLoading(true);
    api<User>('/auth/me').then(value => { if (active) { setUser(value); setError(''); } })
      .catch(reason => { if (active) {
        setUser(null);
        setError(reason instanceof ApiError && reason.status === 401 ? '' : errorMessage(reason));
      } }).finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [revision]);

  useEffect(() => {
    const expired = () => { setUser(null); setError('Your session has expired. Please sign in.'); };
    window.addEventListener('session-expired', expired);
    return () => window.removeEventListener('session-expired', expired);
  }, []);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setBusy(true); setError('');
    try {
      if (user) {
        await api('/households', 'POST', { name: form.get('household') });
        setUser(await api<User>('/auth/me'));
      } else {
        setUser(await api<User>(`/auth/${mode}`, 'POST', {
          email: form.get('email'), password: form.get('password'),
          ...(mode === 'register' && { displayName: form.get('displayName') }),
        }));
      }
    } catch (reason) { setError(errorMessage(reason)); }
    finally { setBusy(false); }
  }

  async function logout() {
    setBusy(true); setError('');
    try { await api('/auth/logout', 'POST'); setUser(null); }
    catch (reason) { setError(errorMessage(reason)); }
    finally { setBusy(false); }
  }

  if (loading) return <main><p role="status">Loading your account…</p></main>;
  return <>
    <div className="account-bar">
      <strong>PantryPilot</strong>
      {user && <><span>{user.displayName}{user.household && ` · ${user.household.name}`}</span>
        <button onClick={logout} disabled={busy}>Sign out</button></>}
      <ThemeToggle />
    </div>
    {error && <p role="alert" className="error account-error">{error}</p>}
    {user?.household ? <div key={`${user.id}:${user.household.id}`}><HouseholdManagement user={user} onUserChange={setUser} />{children}</div> : user ? <>
      <HouseholdManagement user={user} onUserChange={setUser} />
      <main><section><h2>Create a new household</h2>
        <form onSubmit={submit}><fieldset disabled={busy}>
          <label>Household name<input name="household" required maxLength={60} /></label>
          <button type="submit">{busy ? 'Please wait…' : 'Create household'}</button>
        </fieldset></form>
      </section></main>
    </> : <main>
      <section><h1>{user ? 'Create your household' : mode === 'login' ? 'Sign in' : 'Create an account'}</h1>
        <form onSubmit={submit}><fieldset disabled={busy}>
          {<>
            {mode === 'register' && <label>Display name<input name="displayName" required maxLength={50} autoComplete="name" /></label>}
            <label>Email<input name="email" type="email" required maxLength={254} autoComplete="username" /></label>
            <label>Password<input name="password" type="password" required minLength={mode === 'register' ? 8 : undefined}
              maxLength={72} autoComplete={mode === 'register' ? 'new-password' : 'current-password'} /></label>
          </>}
          <button type="submit">{busy ? 'Please wait…' : mode === 'login' ? 'Sign in' : 'Register'}</button>
        </fieldset></form>
        {!user && <p><button className="secondary" disabled={busy} onClick={() => {
          setMode(mode === 'login' ? 'register' : 'login'); setError('');
        }}>{mode === 'login' ? 'Create an account' : 'Back to sign in'}</button></p>}
        <button className="secondary" disabled={busy} onClick={() => setRevision(value => value + 1)}>Retry connection</button>
      </section>
    </main>}
  </>;
}
