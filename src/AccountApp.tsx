import { useEffect, useState } from 'react';
import { MealPlanner } from './MealPlanner';
import { ServerPantry } from './ServerPantry';

type View = 'pantry' | 'meal-plans';
const views: Record<View, string> = { pantry: 'Pantry', 'meal-plans': 'Meal plans' };
const fromHash = (): View => location.hash === '#meal-plans' ? 'meal-plans' : 'pantry';

// The signed-in app: switches between the shared pantry and meal planning. The choice is kept
// in the URL hash so a reload (or the back button) returns to the same section.
export function AccountApp() {
  const [view, setView] = useState<View>(fromHash);
  useEffect(() => {
    const changed = () => setView(fromHash());
    window.addEventListener('hashchange', changed);
    return () => window.removeEventListener('hashchange', changed);
  }, []);
  return <>
    <nav className="views" aria-label="Sections">{(Object.keys(views) as View[]).map(key =>
      <a key={key} href={`#${key}`} aria-current={view === key ? 'page' : undefined}>{views[key]}</a>)}
    </nav>
    {view === 'pantry' ? <ServerPantry /> : <MealPlanner />}
  </>;
}
