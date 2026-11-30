import { test, expect, type Page } from '@playwright/test';

const noWaste = { recorded: 0, count: 0, cost: 0, uncosted: 0, byMonth: [], byCategory: [], byReason: [], events: [], categories: [] };

type Item = { id: string; name: string; quantity: number; unit: string; category: string; location: string;
  bestBy: string | null; snoozedUntil: string | null; version: number };

// In-memory stand-in for the backend's item and discard API.
async function mockBackend(page: Page, items: Item[], failDiscard = false) {
  const requests: { path: string; body: any }[] = [];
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
    requests.push({ path, body });
    const item = items.find(i => i.id === path.split('/')[3])!;
    if (path.endsWith('/discard')) {
      if (failDiscard) return route.fulfill({ status: 400, json: { detail: 'Cannot discard more than 1 gal of Milk.' } });
      Object.assign(item, { quantity: item.quantity - body.amount, version: item.version + 1 });
    }
    return route.fulfill({ json: item });
  });
  return requests;
}

const milk = (): Item => ({ id: 'm', name: 'Milk', quantity: 2, unit: 'gal', category: 'Dairy', location: 'Fridge',
  bestBy: '2026-11-27', snoozedUntil: null, version: 0 });
const rice = (): Item => ({ id: 'r', name: 'Rice', quantity: 3, unit: 'kg', category: '', location: 'Pantry',
  bestBy: null, snoozedUntil: null, version: 0 });

test.beforeEach(async ({ page }) => {
  await page.clock.setFixedTime(new Date(2026, 10, 28, 12));
});

test('discarding from the queue sends the amount, reason, and cost', async ({ page }) => {
  const requests = await mockBackend(page, [milk()]);
  await page.goto('/?mode=account');

  await page.getByRole('button', { name: 'Discard Milk', exact: true }).click();
  await expect(page.getByLabel('Amount of Milk to discard')).toHaveValue('2');
  await page.getByLabel('Amount of Milk to discard').fill('1.5');
  await page.getByLabel('Reason').selectOption('spoiled');
  await page.getByLabel('Est. cost ($, optional)').fill('$3.456');
  await page.getByRole('button', { name: 'Confirm discard Milk' }).click();

  await expect(page.getByText('0.5 gal · Fridge · Dairy')).toBeVisible();
  await expect(page.getByLabel('Amount of Milk to discard')).toBeHidden();
  expect(requests).toEqual([{ path: '/api/items/m/discard', body: { amount: 1.5, reason: 'spoiled', cost: 3.46 } }]);
});

test('an undated item can be discarded from the inventory, and a blank cost is left out', async ({ page }) => {
  const requests = await mockBackend(page, [rice()]);
  await page.goto('/?mode=account');

  await page.getByRole('button', { name: 'Discard from inventory: Rice' }).click();
  await page.getByLabel('Amount of Rice to discard').fill('1');
  await page.getByRole('button', { name: 'Confirm discard Rice' }).click();
  await expect(page.getByText('2 kg · Pantry')).toBeVisible();
  expect(requests).toEqual([{ path: '/api/items/r/discard', body: { amount: 1, reason: 'expired' } }]);
});

test('invalid amounts and costs are caught before anything is sent', async ({ page }) => {
  const requests = await mockBackend(page, [rice()]);
  await page.goto('/?mode=account');

  await page.getByRole('button', { name: 'Discard from inventory: Rice' }).click();
  await page.getByLabel('Amount of Rice to discard').fill('4');
  await page.getByRole('button', { name: 'Confirm discard Rice' }).click();
  await expect(page.getByRole('alert')).toHaveText('Cannot discard more than 3 kg of Rice.');

  await page.getByLabel('Amount of Rice to discard').fill('1');
  await page.getByLabel('Est. cost ($, optional)').fill('-2');
  await page.getByRole('button', { name: 'Confirm discard Rice' }).click();
  await expect(page.getByRole('alert')).toHaveText('Enter an estimated cost of zero or more, or leave it blank.');
  expect(requests).toEqual([]);

  await page.getByRole('button', { name: 'Cancel' }).click();
  await expect(page.getByRole('button', { name: 'Discard from inventory: Rice' })).toBeVisible();
});

test('a server error keeps the discard form open with what was typed', async ({ page }) => {
  await mockBackend(page, [milk()], true);
  await page.goto('/?mode=account');

  await page.getByRole('button', { name: 'Discard Milk', exact: true }).click();
  await page.getByLabel('Amount of Milk to discard').fill('1');
  await page.getByRole('button', { name: 'Confirm discard Milk' }).click();
  await expect(page.getByRole('alert')).toHaveText('Cannot discard more than 1 gal of Milk.');
  await expect(page.getByLabel('Amount of Milk to discard')).toHaveValue('1');
  await expect(page.getByText('2 gal · Fridge · Dairy')).toBeVisible();
});

test('an empty item cannot be discarded from the inventory', async ({ page }) => {
  await mockBackend(page, [{ ...rice(), quantity: 0 }]);
  await page.goto('/?mode=account');
  await expect(page.getByRole('button', { name: 'Discard from inventory: Rice' })).toBeDisabled();
});
