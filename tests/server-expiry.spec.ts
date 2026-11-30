import { test, expect, type Page } from '@playwright/test';

const noWaste = { recorded: 0, count: 0, cost: 0, uncosted: 0, byMonth: [], byCategory: [], byReason: [], events: [], categories: [] };

type Item = { id: string; name: string; quantity: number; unit: string; category: string; location: string;
  bestBy: string | null; snoozedUntil: string | null; version: number };

// A small in-memory stand-in for the backend's item API, enough to drive the account screens.
async function mockBackend(page: Page, items: Item[]) {
  const requests: { method: string; path: string; body: any }[] = [];
  await page.route('**/api/**', async route => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    if (path.endsWith('/csrf')) {
      await page.context().addCookies([{ name: 'XSRF-TOKEN', value: 'test', url: 'http://127.0.0.1:5173' }]);
      return route.fulfill({ json: {} });
    }
    if (path.endsWith('/me')) return route.fulfill({ json: { id: 'u', displayName: 'Sam', household: { id: 'h', name: 'Home' } } });
    if (path === '/api/activity') return route.fulfill({ json: [] });
    if (path === '/api/waste/summary') return route.fulfill({ json: noWaste });
    if (path === '/api/waste/goal') return route.fulfill({ json: { monthlyLimit: null, progress: null } });
    if (request.method() === 'GET') return route.fulfill({ json: items });
    const body = request.postDataJSON();
    requests.push({ method: request.method(), path, body });
    const id = path.split('/')[3];
    const item = items.find(i => i.id === id);
    if (request.method() === 'POST' && path === '/api/items') {
      items.push({ ...body, id: `new-${items.length}`, version: 0, snoozedUntil: null });
    } else if (path.endsWith('/snooze') && item) {
      Object.assign(item, { snoozedUntil: body.until, version: item.version + 1 });
    } else if (path.endsWith('/consume') && item) {
      Object.assign(item, { quantity: item.quantity - body.amount, version: item.version + 1 });
    } else if (request.method() === 'PUT' && item) {
      const snoozedUntil = item.bestBy === body.item.bestBy ? item.snoozedUntil : null;
      Object.assign(item, { ...body.item, snoozedUntil, version: item.version + 1 });
    }
    return route.fulfill({ json: item ?? {} });
  });
  return requests;
}

const item = (id: string, name: string, bestBy: string | null, quantity = 1): Item =>
  ({ id, name, quantity, unit: 'each', category: '', location: 'Fridge', bestBy, snoozedUntil: null, version: 0 });

// Freeze the browser clock at midday on 2026-11-28 so statuses do not depend on the real date.
test.beforeEach(async ({ page }) => {
  await page.clock.setFixedTime(new Date(2026, 10, 28, 12));
});

test('server items show best-by statuses and a snooze is saved for tomorrow', async ({ page }) => {
  const requests = await mockBackend(page, [item('m', 'Milk', '2026-11-29'), item('r', 'Rice', null), item('y', 'Yogurt', '2026-12-20')]);
  await page.goto('/?mode=account');

  const queue = page.getByRole('region', { name: /Action queue/ });
  await expect(queue.getByRole('heading', { name: 'Use now 1' })).toBeVisible();
  await expect(queue.getByText('1 each · Expires tomorrow')).toBeVisible();
  await expect(queue.getByText('1 stable')).toBeVisible();
  await expect(page.getByText('Use now Expires tomorrow · Best by 2026-11-29')).toBeVisible();
  await expect(page.getByText('Stable Expires in 22 days · Best by 2026-12-20')).toBeVisible();

  await page.getByRole('button', { name: 'Snooze Milk for 1 day' }).click();
  await expect(queue.getByText('Nothing needs attention right now.')).toBeVisible();
  await expect(queue.getByText('1 stable · 1 snoozed until tomorrow')).toBeVisible();
  expect(requests).toEqual([{ method: 'POST', path: '/api/items/m/snooze', body: { until: '2026-11-29' } }]);

  // The snooze ends at midnight without a reload.
  await page.clock.setFixedTime(new Date(2026, 10, 29, 0, 1));
  await page.clock.runFor(60_000);
  await expect(queue.getByRole('heading', { name: 'Use now 1' })).toBeVisible();
  await expect(queue.getByText('1 each · Expires today')).toBeVisible();
});

test('a best-by date is sent when adding and editing, and editing it clears the snooze', async ({ page }) => {
  const milk = { ...item('m', 'Milk', '2026-11-29'), snoozedUntil: '2026-11-29' };
  const requests = await mockBackend(page, [milk]);
  await page.goto('/?mode=account');

  await page.getByLabel('Name', { exact: true }).fill('Bread');
  await page.getByLabel('Quantity', { exact: true }).fill('2');
  await page.getByLabel('Unit', { exact: true }).fill('loaf');
  await page.getByLabel('Location', { exact: true }).fill('Counter');
  await page.getByLabel('Best by (optional)').fill('2026-11-27');
  await page.getByRole('button', { name: 'Add item', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Expired 1' })).toBeVisible();
  expect(requests[0].body).toMatchObject({ name: 'Bread', quantity: 2, bestBy: '2026-11-27' });

  await page.getByRole('button', { name: 'Edit', exact: true }).first().click();
  await expect(page.getByLabel('Best by (optional)')).toHaveValue('2026-11-29');
  await page.getByLabel('Best by (optional)').fill('2026-12-01');
  await page.getByRole('button', { name: 'Save item' }).click();
  await expect(page.getByRole('heading', { name: 'Use soon 1' })).toBeVisible();
  expect(requests[1]).toMatchObject({ method: 'PUT', path: '/api/items/m', body: { item: { bestBy: '2026-12-01' }, version: 0 } });
});

test('clearing the best-by date sends null', async ({ page }) => {
  const requests = await mockBackend(page, [item('m', 'Milk', '2026-11-29')]);
  await page.goto('/?mode=account');
  await page.getByRole('button', { name: 'Edit', exact: true }).click();
  await page.getByLabel('Best by (optional)').fill('');
  await page.getByRole('button', { name: 'Save item' }).click();
  await expect(page.getByText('Nothing needs attention right now.')).toBeVisible();
  expect(requests[0].body.item.bestBy).toBeNull();
});

test('consuming from the queue checks the amount before sending it', async ({ page }) => {
  const requests = await mockBackend(page, [item('m', 'Milk', '2026-11-28', 2)]);
  await page.goto('/?mode=account');

  await page.getByRole('button', { name: 'Consume Milk from queue' }).click();
  await page.getByLabel('Amount of Milk to consume').fill('3');
  await page.getByRole('button', { name: 'Confirm consume Milk' }).click();
  await expect(page.getByRole('alert')).toHaveText('Cannot consume more than 2 each of Milk.');
  expect(requests).toEqual([]);

  await page.getByLabel('Amount of Milk to consume').fill('0.5');
  await page.getByRole('button', { name: 'Confirm consume Milk' }).click();
  await expect(page.getByText('1.5 each · Expires today')).toBeVisible();
  await expect(page.getByLabel('Amount of Milk to consume')).toBeHidden();
  expect(requests).toEqual([{ method: 'POST', path: '/api/items/m/consume', body: { amount: 0.5 } }]);
});

test('queue actions are paused while an item is being edited', async ({ page }) => {
  await mockBackend(page, [item('m', 'Milk', '2026-11-29')]);
  await page.goto('/?mode=account');
  await page.getByRole('button', { name: 'Edit', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Snooze Milk for 1 day' })).toBeDisabled();
  await expect(page.getByRole('button', { name: 'Consume Milk from queue' })).toBeDisabled();
});
