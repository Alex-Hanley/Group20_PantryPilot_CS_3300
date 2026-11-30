import { test, expect, type Page } from '@playwright/test';

const request = { servings: 2, mealTypes: ['DINNER'], maxPrepMinutes: 30, exclusions: ['peanut'], cuisines: ['Thai'] };
const plan = {
  days: [1, 2, 3, 4, 5].map(day => ({ day, meals: [{ mealType: 'DINNER', recipe: {
    name: `Green curry ${day}`, cuisine: 'Thai', prepMinutes: 25, servings: 2,
    ingredients: [{ name: 'chicken thigh', quantity: 300, unit: 'g' }, { name: 'lime', quantity: 1, unit: 'each' }],
    steps: ['Simmer the curry paste.', 'Add the chicken.'],
  } }] })),
};
const saved = (changes: object = {}) => ({ id: 'p1', status: 'DRAFT', request, plan, createdByName: 'Sam',
  createdAt: '2026-11-30T17:00:00Z', approvedByName: null, approvedAt: null, version: 0, ...changes });

// Mocks the session and the meal-plan API. handle() answers meal-plan calls with a body or a
// full { status, json } response; anything it does not answer gets an empty list.
async function mockApi(page: Page, handle: (method: string, path: string, body: any) => object | undefined) {
  await page.route('**/api/**', async route => {
    const req = route.request();
    const path = new URL(req.url()).pathname;
    if (path.endsWith('/csrf')) {
      await page.context().addCookies([{ name: 'XSRF-TOKEN', value: 'test', url: 'http://127.0.0.1:5173' }]);
      return route.fulfill({ json: {} });
    }
    if (path.endsWith('/me')) return route.fulfill({ json: { id: 'u', displayName: 'Sam', household: { id: 'h', name: 'Home', role: 'OWNER' } } });
    if (req.method() !== 'GET') expect(req.headers()['x-xsrf-token']).toBe('test');
    const answer = handle(req.method(), path, req.method() === 'GET' ? undefined : req.postDataJSON());
    // A { json } or { status } answer is a full response; anything else is the JSON body.
    const full = answer && !Array.isArray(answer) && ('json' in answer || typeof (answer as { status?: unknown }).status === 'number');
    return route.fulfill(full ? answer : { json: answer ?? [] });
  });
}

test('proposes, explains a rejected plan, saves a valid draft, and approves it', async ({ page }) => {
  const proposals: object[] = [];
  let plans: object[] = [];
  await mockApi(page, (method, path, body) => {
    if (path === '/api/meal-plans' && method === 'GET') return plans;
    if (path === '/api/meal-plans/proposals') {
      proposals.push(body);
      if (proposals.length === 1) return { json: { status: 'INVALID', plan, draft: null,
        violations: [{ path: 'days[2].meals[0].recipe.prepMinutes', message: 'takes 50 minutes; the limit is 30' }],
        attempts: [{ number: 1, outcome: 'INVALID', violations: [] }, { number: 2, outcome: 'INVALID', violations: [] }] } };
      const draft = saved();
      plans = [draft];
      return { json: { status: 'VALID', plan, violations: [], draft,
        attempts: [{ number: 1, outcome: 'INVALID', violations: [{ path: 'days[0]', message: 'x' }] }, { number: 2, outcome: 'VALID', violations: [] }] } };
    }
    if (path === '/api/meal-plans/p1/approve') {
      expect(body).toEqual({ version: 0 });
      plans = [saved({ status: 'APPROVED', approvedByName: 'Sam', approvedAt: '2026-11-30T18:00:00Z', version: 1 })];
      return { json: plans[0] };
    }
  });

  await page.goto('/?mode=account');
  await page.getByRole('link', { name: 'Meal plans' }).click();
  await expect(page.getByText('No saved plans yet.')).toBeVisible();

  // Mistakes are caught in the browser; no AI call is made.
  await page.getByLabel('Servings per meal').fill('0');
  await page.getByLabel('Dinner').uncheck();
  await page.getByRole('button', { name: 'Propose a plan' }).click();
  await expect(page.getByText('Servings must be between 1 and 12.')).toBeVisible();
  await expect(page.getByText('Choose at least one meal.')).toBeVisible();
  expect(proposals).toHaveLength(0);

  await page.getByLabel('Servings per meal').fill('2');
  await page.getByLabel('Dinner').check();
  await page.getByLabel('Maximum prep time (minutes)').fill('30');
  await page.getByLabel('Foods to avoid (comma separated, optional)').fill('peanut, Peanut');
  await page.getByLabel('Preferred cuisines (comma separated, optional)').fill('Thai');
  await page.getByRole('button', { name: 'Propose a plan' }).click();
  await expect(page.getByRole('heading', { name: 'No plan met your constraints' })).toBeVisible();
  await expect(page.getByText('The AI tried 2 times and could not meet every constraint. Nothing was saved.')).toBeVisible();
  await expect(page.getByText('Day 3, meal 1: takes 50 minutes; the limit is 30')).toBeVisible();
  expect(proposals[0]).toEqual(request);

  await page.getByRole('button', { name: 'Propose a plan' }).click();
  await expect(page.getByRole('heading', { name: 'Draft plan' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'No plan met your constraints' })).toBeHidden();
  await expect(page.getByText('The first plan broke 1 rule; the AI fixed it on attempt 2.', { exact: false })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Day 5' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Dinner: Green curry 1' })).toBeVisible();
  await page.getByText('Ingredients and steps').first().click();
  await expect(page.getByText('300 g chicken thigh').first()).toBeVisible();
  await expect(page.getByText('1 × lime').first()).toBeVisible();

  await page.getByRole('button', { name: 'Approve plan' }).click();
  await expect(page.getByRole('heading', { name: 'Approved plan' })).toBeVisible();
  await expect(page.getByText('This plan is approved and ready for the shopping list.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Discard draft' })).toBeHidden();
  await page.getByLabel('Show').selectOption('DRAFT');
  await expect(page.getByText('No drafts.')).toBeVisible();
  await page.getByLabel('Show').selectOption('APPROVED');
  await expect(page.getByText(/Approved by Sam/)).toBeVisible();

  // The section is kept in the URL, and saved plans come back from the server.
  await page.reload();
  await expect(page.getByRole('heading', { name: 'Meal plans', level: 1 })).toBeVisible();
  await expect(page.getByText('2 servings · Dinner · ≤ 30 min · Thai · no peanut')).toBeVisible();
});

test('shows AI provider failures and lets the user try again', async ({ page }) => {
  let calls = 0;
  await mockApi(page, (_method, path) => {
    if (path !== '/api/meal-plans/proposals') return undefined;
    calls++;
    if (calls === 1) return { status: 504, json: { detail: 'The AI provider did not answer in time. Try again shortly.', reason: 'TIMEOUT' } };
    return { status: 503, json: { detail: 'AI meal planning is not set up on this server.', reason: 'NOT_CONFIGURED' } };
  });
  await page.goto('/?mode=account#meal-plans');
  await page.getByRole('button', { name: 'Propose a plan' }).click();
  await expect(page.getByRole('alert')).toHaveText('The AI provider did not answer in time. Try again shortly.');
  await expect(page.getByRole('button', { name: 'Propose a plan' })).toBeEnabled();
  await page.getByRole('button', { name: 'Propose a plan' }).click();
  await expect(page.getByRole('alert')).toHaveText('AI meal planning is not set up on this server.');
  await expect(page.getByText('No saved plans yet.')).toBeVisible();
});

test('discarding needs a second click and a stale approval reloads the list', async ({ page }) => {
  let plans: object[] = [saved(), saved({ id: 'p2', request: { ...request, servings: 4 } })];
  await mockApi(page, (method, path) => {
    if (path === '/api/meal-plans' && method === 'GET') return plans;
    if (path === '/api/meal-plans/p1' && method === 'DELETE') { plans = plans.slice(1); return { status: 204 }; }
    if (path === '/api/meal-plans/p2/approve') {
      plans = [saved({ id: 'p2', request: { ...request, servings: 4 }, status: 'APPROVED', approvedByName: 'Alex',
        approvedAt: '2026-11-30T18:00:00Z', version: 1 })];
      return { status: 409, json: { detail: 'This meal plan is already approved.' } };
    }
  });
  await page.goto('/?mode=account#meal-plans');
  await page.getByRole('button', { name: /View plan: 2 servings/ }).click();
  await page.getByRole('button', { name: 'Discard draft' }).click();
  await page.getByRole('button', { name: 'Keep draft' }).click();
  await page.getByRole('button', { name: 'Discard draft' }).click();
  await page.getByRole('button', { name: 'Confirm discard' }).click();
  await expect(page.getByRole('button', { name: /View plan: 2 servings/ })).toBeHidden();
  await expect(page.getByRole('heading', { name: 'Draft plan' })).toBeHidden();

  await page.getByRole('button', { name: /View plan: 4 servings/ }).click();
  await page.getByRole('button', { name: 'Approve plan' }).click();
  await expect(page.getByRole('alert')).toHaveText('This meal plan is already approved.');
  await expect(page.getByRole('heading', { name: 'Approved plan' })).toBeVisible();
  await expect(page.getByText(/Approved by Alex/)).toBeVisible();
});
