import { readFileSync } from 'node:fs';
import { test, expect, type Page } from '@playwright/test';

const row = (key: string, label: string, count: number, cost: number) => ({ key, label, count, cost });
const summary = {
  recorded: 2, count: 2, cost: 22, uncosted: 0,
  byMonth: [row('2026-11', 'Nov 2026', 2, 22)],
  byCategory: [row('Dairy', 'Dairy', 1, 20), row('Uncategorized', 'Uncategorized', 1, 2)],
  byReason: [row('expired', 'Expired', 2, 22)],
  events: [
    { id: 'a', itemId: 'm', itemName: 'Milk', quantity: 1, unit: 'gal', category: 'Dairy', reason: 'expired', cost: 20, time: '2026-11-20T15:00:00Z' },
    { id: 'b', itemId: 'b', itemName: 'Bread', quantity: 1, unit: 'loaf', category: '', reason: 'expired', cost: 2, time: '2026-11-10T15:00:00Z' },
  ],
  categories: ['Dairy', 'Uncategorized'],
};
const progress = (limit: number, status: string) => ({
  month: '2026-11', spent: 22, limit, remaining: Math.max(0, limit - 22), status, uncosted: 0, daysLeft: 3,
  previousMonth: '2026-10', previousSpent: 5,
});

// Serves the account screens with a goal the page can set, change, and remove.
async function mockBackend(page: Page, failPut = false) {
  const requests: { method: string; url: URL; body: any }[] = [];
  let goal: { monthlyLimit: number | null; progress: object | null } = { monthlyLimit: null, progress: null };
  let activity: object[] = [];
  await page.route('**/api/**', async route => {
    const request = route.request();
    const url = new URL(request.url());
    if (url.pathname.endsWith('/csrf')) {
      await page.context().addCookies([{ name: 'XSRF-TOKEN', value: 'test', url: 'http://127.0.0.1:5173' }]);
      return route.fulfill({ json: {} });
    }
    if (url.pathname.endsWith('/me')) return route.fulfill({ json: { id: 'u', displayName: 'Sam', household: { id: 'h', name: 'Home' } } });
    if (url.pathname === '/api/activity') return route.fulfill({ json: activity });
    if (url.pathname === '/api/items') return route.fulfill({ json: [] });
    if (url.pathname === '/api/waste/summary') return route.fulfill({ json: summary });
    if (request.method() !== 'GET') requests.push({ method: request.method(), url, body: request.postDataJSON() });
    if (request.method() === 'PUT') {
      if (failPut) return route.fulfill({ status: 400, json: { detail: 'Enter a monthly limit of zero dollars or more.' } });
      const limit = request.postDataJSON().monthlyLimit;
      goal = { monthlyLimit: limit, progress: progress(limit, limit < 22 ? 'over' : limit * 0.8 <= 22 ? 'near' : 'on-track') };
      activity = [{ id: 'g', message: `Set the monthly waste goal to $${limit.toFixed(2)}`, actorName: 'Sam', time: '2026-11-28T17:00:00Z' }];
    }
    if (request.method() === 'DELETE') {
      goal = { monthlyLimit: null, progress: null };
      return route.fulfill({ status: 204 });
    }
    return route.fulfill({ json: goal });
  });
  return requests;
}

test.beforeEach(async ({ page }) => {
  await page.clock.setFixedTime(new Date(2026, 10, 28, 12));
});

test('setting a goal saves it on the server and shows the server progress', async ({ page }) => {
  const requests = await mockBackend(page);
  await page.goto('/?mode=account');
  const goal = page.getByRole('group', { name: 'Monthly goal' });

  await goal.getByLabel('Monthly limit ($)').fill('$25');
  await goal.getByRole('button', { name: 'Set goal' }).click();
  await expect(goal.getByText('$22.00 of $25.00 in Nov 2026')).toBeVisible();
  await expect(goal.getByText('Close to the limit · $3.00 left with 3 days to go this month')).toBeVisible();
  await expect(goal.getByText('Last month (Oct 2026): $5.00')).toBeVisible();
  await expect(page.getByText('Sam: Set the monthly waste goal to $25.00')).toBeVisible();
  expect(requests).toHaveLength(1);
  expect(requests[0].method).toBe('PUT');
  expect(requests[0].body).toEqual({ monthlyLimit: 25 });
  expect(requests[0].url.searchParams.get('zone')).toBeTruthy();

  await goal.getByRole('button', { name: 'Change goal' }).click();
  await expect(goal.getByLabel('Monthly limit ($)')).toHaveValue('25');
  await goal.getByLabel('Monthly limit ($)').fill('20');
  await goal.getByRole('button', { name: 'Save goal' }).click();
  await expect(goal.getByText('Over the goal · $2.00 over with 3 days to go this month')).toBeVisible();
});

test('a zero goal is a real goal, and removing it asks first', async ({ page }) => {
  const requests = await mockBackend(page);
  await page.goto('/?mode=account');
  const goal = page.getByRole('group', { name: 'Monthly goal' });
  await goal.getByLabel('Monthly limit ($)').fill('0');
  await goal.getByRole('button', { name: 'Set goal' }).click();
  await expect(goal.getByText('$22.00 of $0.00 in Nov 2026')).toBeVisible();

  page.once('dialog', dialog => dialog.dismiss());
  await goal.getByRole('button', { name: 'Remove goal' }).click();
  await expect(goal.getByText('$22.00 of $0.00 in Nov 2026')).toBeVisible();
  page.once('dialog', dialog => dialog.accept());
  await goal.getByRole('button', { name: 'Remove goal' }).click();
  await expect(goal.getByRole('button', { name: 'Set goal' })).toBeVisible();
  expect(requests.map(r => r.method)).toEqual(['PUT', 'DELETE']);
});

test('an invalid or rejected limit keeps the form open', async ({ page }) => {
  const requests = await mockBackend(page, true);
  await page.goto('/?mode=account');
  const goal = page.getByRole('group', { name: 'Monthly goal' });

  await goal.getByLabel('Monthly limit ($)').fill('-5');
  await goal.getByRole('button', { name: 'Set goal' }).click();
  await expect(page.getByRole('alert')).toHaveText('Enter a monthly limit of zero dollars or more.');
  expect(requests).toEqual([]);

  await goal.getByLabel('Monthly limit ($)').fill('5');
  await goal.getByRole('button', { name: 'Set goal' }).click();
  await expect(page.getByRole('alert')).toHaveText('Enter a monthly limit of zero dollars or more.');
  await expect(goal.getByLabel('Monthly limit ($)')).toHaveValue('5');
  expect(requests).toHaveLength(1);
});

test('the CSV export contains the filtered summary from the server', async ({ page }) => {
  await mockBackend(page);
  await page.goto('/?mode=account');
  const waste = page.getByRole('region', { name: 'Waste' });
  await expect(waste.getByText('$22.00 estimated · 2 discards')).toBeVisible();
  await waste.getByLabel('Reason').selectOption('expired');

  const downloading = page.waitForEvent('download');
  await waste.getByRole('button', { name: 'Export CSV' }).click();
  const file = await downloading;
  expect(file.suggestedFilename()).toBe('pantrypilot-waste-2026-11-28.csv');
  const text = readFileSync(await file.path(), 'utf8');
  expect(text).toBe('﻿' + [
    'Section,Name,Discards,Estimated cost (USD)',
    'Filter,All dates; All categories; Expired,,',
    'Total,All matching discards,2,22.00',
    'Total,Without a cost estimate,0,',
    'Month,Nov 2026,2,22.00',
    'Category,Dairy,1,20.00',
    'Category,Uncategorized,1,2.00',
    'Reason,Expired,2,22.00',
  ].join('\r\n') + '\r\n');
});
