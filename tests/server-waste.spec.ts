import { test, expect, type Page } from '@playwright/test';

const row = (key: string, label: string, count: number, cost: number) => ({ key, label, count, cost });
const summary = {
  recorded: 2, count: 2, cost: 4, uncosted: 1,
  byMonth: [row('2026-11', 'Nov 2026', 2, 4)],
  byCategory: [row('Dairy', 'Dairy', 1, 4), row('Uncategorized', 'Uncategorized', 1, 0)],
  byReason: [row('expired', 'Expired', 1, 4), row('spoiled', 'Spoiled', 1, 0)],
  events: [
    { id: 'a', itemId: 'm', itemName: 'Milk', quantity: 1, unit: 'gal', category: 'Dairy', reason: 'expired', cost: 4, time: '2026-11-20T15:00:00Z' },
    { id: 'b', itemId: 'b', itemName: 'Bread', quantity: 0.5, unit: 'loaf', category: '', reason: 'spoiled', cost: null, time: '2026-11-10T15:00:00Z' },
  ],
  categories: ['Dairy', 'Uncategorized'],
};
const empty = { recorded: 0, count: 0, cost: 0, uncosted: 0, byMonth: [], byCategory: [], byReason: [], events: [], categories: [] };

// Serves the account screens, recording every waste summary query the page makes.
async function mockBackend(page: Page, summaryFor: (params: URLSearchParams) => object | null) {
  const queries: URLSearchParams[] = [];
  let milk = { id: 'm', name: 'Milk', quantity: 2, unit: 'gal', category: 'Dairy', location: 'Fridge', bestBy: null, snoozedUntil: null, version: 0 };
  await page.route('**/api/**', async route => {
    const request = route.request();
    const url = new URL(request.url());
    if (url.pathname.endsWith('/csrf')) {
      await page.context().addCookies([{ name: 'XSRF-TOKEN', value: 'test', url: 'http://127.0.0.1:5173' }]);
      return route.fulfill({ json: {} });
    }
    if (url.pathname.endsWith('/me')) return route.fulfill({ json: { id: 'u', displayName: 'Sam', household: { id: 'h', name: 'Home' } } });
    if (url.pathname === '/api/households/current') return route.fulfill({ json: { id: 'h', name: 'Home', role: 'MEMBER', members: [{ userId: 'u', displayName: 'Sam', role: 'MEMBER' }] } });
    if (url.pathname === '/api/activity') return route.fulfill({ json: [] });
    if (url.pathname === '/api/waste/summary') {
      queries.push(url.searchParams);
      const body = summaryFor(url.searchParams);
      return body ? route.fulfill({ json: body }) : route.fulfill({ status: 500, json: { detail: 'Waste is unavailable.' } });
    }
    if (url.pathname === '/api/waste/goal') return route.fulfill({ json: { monthlyLimit: null, progress: null } });
    if (url.pathname === '/api/items' && request.method() === 'GET') return route.fulfill({ json: [milk] });
    if (url.pathname === '/api/items' && request.method() !== 'GET') {
      const body = request.postDataJSON() as { amount: number };
      milk = { ...milk, quantity: milk.quantity - body.amount, version: milk.version + 1 };
      return route.fulfill({ json: milk });
    }
    return route.fulfill({ json: [] });
  });
  return queries;
}

test('the server summary is shown with its totals, breakdowns, and discards', async ({ page }) => {
  const queries = await mockBackend(page, () => summary);
  await page.goto('/?mode=account');

  const waste = page.getByRole('region', { name: 'Waste' });
  await expect(waste.getByText('$4.00 estimated · 2 discards · 1 without a cost estimate')).toBeVisible();
  await expect(waste.getByRole('table', { name: 'By month' }).getByRole('row', { name: 'Nov 2026 2 $4.00' })).toBeVisible();
  await expect(waste.getByRole('table', { name: 'By category' }).getByRole('row', { name: 'Uncategorized 1 $0.00' })).toBeVisible();
  await expect(waste.getByRole('table', { name: 'Discards' }).getByRole('row', { name: /Bread · Uncategorized 0.5 loaf Spoiled —/ })).toBeVisible();
  expect(queries[0].get('zone')).toBeTruthy();
  expect([...queries[0].keys()]).toEqual(['zone']);
});

test('changing a filter asks the server again with that filter', async ({ page }) => {
  const queries = await mockBackend(page, params => params.get('reason') === 'other' ? { ...empty, recorded: 2, categories: summary.categories } : summary);
  await page.goto('/?mode=account');
  const waste = page.getByRole('region', { name: 'Waste' });
  await expect(waste.getByText('$4.00 estimated · 2 discards')).toBeVisible();

  await waste.getByLabel('Category').selectOption('Dairy');
  await waste.getByLabel('From').fill('2026-11-01');
  await waste.getByLabel('Reason').selectOption('other');
  await expect(waste.getByText('No discards match these filters.')).toBeVisible();
  const last = queries.at(-1)!;
  expect(Object.fromEntries(last)).toMatchObject({ category: 'Dairy', from: '2026-11-01', reason: 'other' });

  await waste.getByRole('button', { name: 'Clear filters' }).click();
  await expect(waste.getByText('$4.00 estimated · 2 discards')).toBeVisible();
  expect([...queries.at(-1)!.keys()]).toEqual(['zone']);
});

test('a household without discards sees the empty message', async ({ page }) => {
  await mockBackend(page, () => empty);
  await page.goto('/?mode=account');
  await expect(page.getByText('Discarded food will appear here. Use Discard in the queue or inventory to record it.')).toBeVisible();
});

test('a new discard reloads the summary', async ({ page }) => {
  let discarded = false;
  const queries = await mockBackend(page, () => discarded ? summary : empty);
  await page.route('**/api/items/m/discard', async route => {
    discarded = true;
    await route.fallback();
  });
  await page.goto('/?mode=account');
  await expect(page.getByText('Discarded food will appear here.', { exact: false })).toBeVisible();
  const before = queries.length;

  await page.getByRole('button', { name: 'Discard from inventory: Milk' }).click();
  await page.getByRole('button', { name: 'Confirm discard Milk' }).click();
  await expect(page.getByText('$4.00 estimated · 2 discards')).toBeVisible();
  expect(queries.length).toBeGreaterThan(before);
});

test('a failed summary shows an error in the waste section only', async ({ page }) => {
  await mockBackend(page, () => null);
  await page.goto('/?mode=account');
  await expect(page.getByRole('region', { name: 'Waste' }).getByRole('alert')).toHaveText('Waste is unavailable.');
  await expect(page.getByText('2 gal · Fridge · Dairy')).toBeVisible();
});
