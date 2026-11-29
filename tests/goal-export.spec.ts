import { test, expect, type Page } from '@playwright/test';
import { readFile } from 'node:fs/promises';

const storageKey = 'pantrypilot.inventory.v1';
const saved = (page: Page) => page.evaluate(key => JSON.parse(localStorage.getItem(key)!), storageKey);
const waste = (page: Page) => page.getByRole('region', { name: 'Waste' });
const goal = (page: Page) => waste(page).getByRole('group', { name: 'Monthly goal' });

const event = (itemName: string, category: string, reason: string, time: string, cost?: number) =>
  ({ id: `${itemName}-${time}`, itemId: itemName, itemName, quantity: 1, unit: 'each', category, reason, time,
    ...(cost !== undefined && { cost }) });

// Two November discards ($3.25 costed, one without a cost) and one in October ($3.50).
const discards = [
  event('Milk', 'Dairy', 'expired', '2026-10-05T17:00:00.000Z', 3.5),
  event('Yogurt', 'Dairy', 'spoiled', '2026-11-02T17:00:00.000Z', 1.25),
  event('Bread', 'Bakery', 'expired', '2026-11-20T17:00:00.000Z', 2),
  event('Soup', '', 'leftovers', '2026-11-27T17:00:00.000Z'),
];

async function seed(page: Page, data: object) {
  await page.evaluate(([key, value]) => localStorage.setItem(key, value), [storageKey, JSON.stringify(data)]);
  await page.reload();
}

async function setGoal(page: Page, limit: string) {
  await goal(page).getByLabel('Monthly limit ($)').fill(limit);
  await goal(page).getByRole('button', { name: /^(Set|Save) goal$/ }).click();
}

test.beforeEach(async ({ page }) => {
  await page.clock.setFixedTime(new Date(2026, 10, 29, 12));
  await page.goto('/');
});

test('setting a goal shows this month against the limit and persists', async ({ page }) => {
  await seed(page, { items: [], history: [], discards });
  await expect(goal(page)).toContainText('Set a limit on the estimated cost');
  await setGoal(page, '10');

  await expect(goal(page)).toContainText('$3.25 of $10.00 in Nov 2026');
  await expect(goal(page)).toContainText('On track · $6.75 left with 2 days to go this month');
  await expect(goal(page)).toContainText('Last month (Oct 2026): $3.50 · 1 discard this month without a cost estimate is not counted');
  await expect(goal(page).getByRole('meter')).toHaveAttribute('value', '3.25');
  await expect(page.getByText('Set the monthly waste goal to $10.00', { exact: true })).toBeVisible();

  await page.reload();
  expect((await saved(page)).wasteGoal).toEqual({ monthlyLimit: 10 });
  await expect(goal(page)).toContainText('$3.25 of $10.00 in Nov 2026');
});

test('the status changes near and over the limit', async ({ page }) => {
  await seed(page, { items: [], history: [], discards, wasteGoal: { monthlyLimit: 4 } });
  await expect(goal(page)).toContainText('Close to the limit · $0.75 left');

  await goal(page).getByRole('button', { name: 'Change goal' }).click();
  await expect(goal(page).getByLabel('Monthly limit ($)')).toHaveValue('4');
  await setGoal(page, '3');
  await expect(goal(page)).toContainText('Over the goal · $0.25 over');
});

test('the goal ignores the waste filters', async ({ page }) => {
  await seed(page, { items: [], history: [], discards, wasteGoal: { monthlyLimit: 10 } });
  await waste(page).getByRole('group', { name: 'Waste filters' }).getByLabel('Reason').selectOption('spoiled');
  await expect(waste(page)).toContainText('$1.25 estimated · 1 discard');
  await expect(goal(page)).toContainText('$3.25 of $10.00');
});

test('an invalid limit is rejected and the goal can be removed', async ({ page }) => {
  await setGoal(page, '-5');
  await expect(page.getByRole('alert')).toContainText('Enter a monthly limit of zero dollars or more.');
  expect(await page.evaluate(key => localStorage.getItem(key), storageKey)).toBeNull();

  await setGoal(page, '0');
  await expect(goal(page)).toContainText('$0.00 of $0.00');
  page.on('dialog', dialog => dialog.accept());
  await goal(page).getByRole('button', { name: 'Remove goal' }).click();
  await expect(goal(page)).toContainText('Set a limit on the estimated cost');
  expect(await saved(page)).not.toHaveProperty('wasteGoal');
  await expect(page.getByText('Removed the monthly waste goal', { exact: true })).toBeVisible();
});

test('other changes keep the goal', async ({ page }) => {
  await seed(page, { items: [], history: [], wasteGoal: { monthlyLimit: 10 } });
  await page.getByLabel('Name', { exact: true }).fill('Rice');
  await page.getByRole('button', { name: 'Add item', exact: true }).click();
  expect((await saved(page)).wasteGoal).toEqual({ monthlyLimit: 10 });
});

test('exporting downloads the filtered summary as CSV', async ({ page }) => {
  await seed(page, { items: [], history: [], discards });
  await waste(page).getByRole('group', { name: 'Waste filters' }).getByLabel('From').fill('2026-11-01');

  const downloading = page.waitForEvent('download');
  await waste(page).getByRole('button', { name: 'Export CSV' }).click();
  const download = await downloading;
  expect(download.suggestedFilename()).toBe('pantrypilot-waste-2026-11-29.csv');
  const csv = (await readFile(await download.path(), 'utf8')).replace(/^﻿/, '');
  expect(csv.split('\r\n').slice(0, 5)).toEqual([
    'Section,Name,Discards,Estimated cost (USD)',
    'Filter,2026-11-01 to any date; All categories; All reasons,,',
    'Total,All matching discards,3,3.25',
    'Total,Without a cost estimate,1,',
    'Month,Nov 2026,3,3.25',
  ]);
});

test('export is disabled when no discards match', async ({ page }) => {
  await seed(page, { items: [], history: [], discards });
  await waste(page).getByRole('group', { name: 'Waste filters' }).getByLabel('From').fill('2026-12-01');
  await expect(waste(page).getByRole('button', { name: 'Export CSV' })).toBeDisabled();
});
