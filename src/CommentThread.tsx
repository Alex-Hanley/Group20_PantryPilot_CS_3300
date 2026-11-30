import { useEffect, useState, type FormEvent } from 'react';
import { api, errorMessage } from './api';

type Comment = { id: string; authorUserId: string; authorName: string | null; body: string; createdAt: string; updatedAt: string };

export function CommentThread({ resourceType, resourceId, currentUserId }: {
  resourceType: 'MEAL_PLAN' | 'SHOPPING_LIST'; resourceId: string; currentUserId?: string;
}) {
  const [comments, setComments] = useState<Comment[]>([]);
  const [body, setBody] = useState('');
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState('');

  async function refresh() {
    setComments(await api<Comment[]>(`/comments?resourceType=${resourceType}&resourceId=${encodeURIComponent(resourceId)}`));
  }

  useEffect(() => {
    let active = true;
    setBusy(true);
    refresh().catch(reason => { if (active) setError(errorMessage(reason)); }).finally(() => { if (active) setBusy(false); });
    return () => { active = false; };
  }, [resourceType, resourceId]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!body.trim()) return;
    setBusy(true); setError('');
    try {
      await api('/comments', 'POST', { resourceType, resourceId, body: body.trim() });
      setBody(''); await refresh();
    } catch (reason) { setError(errorMessage(reason)); }
    finally { setBusy(false); }
  }

  async function remove(id: string) {
    if (!window.confirm('Remove this comment?')) return;
    setBusy(true); setError('');
    try { await api(`/comments/${id}`, 'DELETE'); await refresh(); }
    catch (reason) { setError(errorMessage(reason)); }
    finally { setBusy(false); }
  }

  return <section className="comments" aria-labelledby={`comments-${resourceId}`}>
    <h3 id={`comments-${resourceId}`}>Comments</h3>
    {error && <p role="alert" className="error">{error}</p>}
    <form onSubmit={submit}><fieldset disabled={busy}>
      <label>Add a comment<textarea value={body} maxLength={1000} rows={3} onChange={event => setBody(event.target.value)} /></label>
      <button type="submit">Add comment</button>
    </fieldset></form>
    {busy && comments.length === 0 ? <p role="status">Loading comments…</p> : comments.length === 0 ? <p className="empty">No comments yet.</p> :
      <ul className="comment-list">{comments.map(comment => <li key={comment.id}>
        <div><strong>{comment.authorName ?? 'Former member'}</strong><p>{comment.body}</p>
          <time dateTime={comment.createdAt}>{new Date(comment.createdAt).toLocaleString()}</time></div>
        {comment.authorUserId === currentUserId && <button className="secondary" disabled={busy} onClick={() => void remove(comment.id)}>Remove</button>}
      </li>)}</ul>}
  </section>;
}