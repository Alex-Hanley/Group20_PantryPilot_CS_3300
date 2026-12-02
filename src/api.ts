export class ApiError extends Error {
  constructor(public status: number, message: string) { super(message); }
}

async function response<T>(res: Response): Promise<T> {
  if (!res.ok) {
    let detail = res.status === 401 ? 'Your session has expired. Please sign in.' : `Request failed (${res.status}).`;
    try {
      const problem = await res.json();
      if (typeof problem.detail === 'string') detail = problem.detail;
      if (problem.errors && typeof problem.errors === 'object') {
        detail += ' ' + Object.entries(problem.errors).map(([field, message]) => `${field}: ${message}`).join('; ');
      }
    } catch { /* Empty error responses still have a useful status message. */ }
    throw new ApiError(res.status, detail);
  }
  return res.status === 204 ? undefined as T : res.json();
}

// Same-origin cookies stay in the browser; no session credentials enter localStorage.
export async function api<T>(path: string, method = 'GET', body?: unknown): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' };
  if (method !== 'GET') {
    await response(await fetch('/api/auth/csrf', { credentials: 'same-origin', cache: 'no-store' }));
    const cookie = document.cookie.split('; ').find(value => value.startsWith('XSRF-TOKEN='));
    if (!cookie) throw new Error('Could not initialize request protection. Allow cookies and try again.');
    headers['X-XSRF-TOKEN'] = decodeURIComponent(cookie.slice('XSRF-TOKEN='.length));
    headers['Content-Type'] = 'application/json';
  }
  try {
    return await response<T>(await fetch(`/api${path}`, {
      method, credentials: 'same-origin', cache: 'no-store', headers,
      ...(body !== undefined && { body: JSON.stringify(body) }),
    }));
  } catch (error) {
    if (error instanceof ApiError && error.status === 401 && !path.startsWith('/auth/')) {
      window.dispatchEvent(new Event('session-expired'));
    }
    throw error;
  }
}

export const errorMessage = (error: unknown) => error instanceof Error ? error.message : 'Could not complete the request.';
export type Household = { id: string; name: string; role: 'OWNER' | 'MEMBER' };
export type User = { id: string; displayName: string; email: string; household: Household | null };
export type HouseholdMember = { userId: string; displayName: string; role: 'OWNER' | 'MEMBER' };
export type HouseholdDetails = Household & { members: HouseholdMember[] };
export type InviteSummary = { id: string; createdAt: string; expiresAt: string };
export type CreatedInvite = InviteSummary & { code: string };
