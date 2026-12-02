import { test, expect, type Page } from '@playwright/test';

const storageKey = 'pantrypilot.inventory.v1';
const saved = (page: Page) => page.evaluate(key => JSON.parse(localStorage.getItem(key)!), storageKey);
const waste = (page: Page) => page.getByRole('region', { name: 'Waste' });

async function addItem(page: Page, name: string, quantity: string, category = '') {
  await page.getByLabel('Name', { exact: true }).fill(name);
  await page.getByLabel('Quantity', { exact: true }).fill(quantity);
  await page.getByLabel('Unit', { exact: true }).fill('each');
  await page.getByLabel('Category (optional)').fill(category);
  await page.getByRole('button', { name: 'Add item', exact: true }).click();
}

async function discardFromInventory(page: Page, name: string, amount: string, reason: string, cost: string) {
  await page.getByRole('button', { name: `Discard from inventory: ${name}` }).click();
  await page.getByLabel(`Amount of ${name} to discard`).fill(amount);
  await page.getByLabel('Reason').selectOption(reason);
  await page.getByLabel('Est. cost ($, optional)').fill(cost);
  await page.getByRole('button', { name: `Confirm discard ${name}` }).click();
}

// Seed discards on fixed dates without going through the UI.
const event = (itemName: string, category: string, reason: string, time: string, cost?: number) =>
  ({ id: `${itemName}-${time}`, itemId: itemName, itemName, quantity: 1, unit: 'each', category, reason, time,
    ...(cost !== undefined && { cost }) });

test.beforeEach(async ({ page }) => {
  await page.clock.setFixedTime(new Date(2026, 10, 28, 12));
  await page.goto('/');
});

test('an undated item can be discarded from the inventory with a cost', async ({ page }) => {
  await expect(waste(page)).toContainText('Discarded food will appear here.');
  await addItem(page, 'Bread', '2', 'Bakery');
  await discardFromInventory(page, 'Bread', '1', 'spoiled', '$2.50');

  const inventory = page.getByRole('region', { name: 'Inventory' });
  await expect(inventory.getByText('1 each', { exact: true })).toBeVisible();
  await expect(waste(page)).toContainText('$2.50 estimated · 1 discard');
  const { discards } = await saved(page);
  expect(discards[0]).toMatchObject({ itemName: 'Bread', quantity: 1, category: 'Bakery', reason: 'spoiled', cost: 2.5 });
});

test('a blank cost is saved as not recorded and counted separately', async ({ page }) => {
  await addItem(page, 'Soup', '1');
  await discardFromInventory(page, 'Soup', '1', 'leftovers', '');
  expect((await saved(page)).discards[0]).not.toHaveProperty('cost');
  await expect(waste(page)).toContainText('$0.00 estimated · 1 discard · 1 without a cost estimate');
  await expect(page.getByRole('button', { name: 'Discard from inventory: Soup' })).toBeDisabled();
});

test('an invalid cost is rejected without changing stock', async ({ page }) => {
  await addItem(page, 'Bread', '2');
  const before = await page.evaluate(key => localStorage.getItem(key), storageKey);
  await discardFromInventory(page, 'Bread', '1', 'spoiled', '-3');
  await expect(page.getByRole('alert')).toContainText('Enter an estimated cost of zero or more');
  await expect(page.getByLabel('Amount of Bread to discard')).toBeVisible();
  expect(await page.evaluate(key => localStorage.getItem(key), storageKey)).toBe(before);
});

test('discarding from the queue can record a cost too', async ({ page }) => {
  await page.getByLabel('Name', { exact: true }).fill('Milk');
  await page.getByLabel('Best by (optional)').fill('2026-11-27');
  await page.getByRole('button', { name: 'Add item', exact: true }).click();
  await page.getByRole('button', { name: 'Discard Milk', exact: true }).click();
  await page.getByLabel('Est. cost ($, optional)').fill('4');
  await page.getByRole('button', { name: 'Confirm discard Milk' }).click();
  await expect(waste(page)).toContainText('$4.00 estimated');
});

test('the summary groups discards and follows the filters', async ({ page }) => {
  const discards = [
    event('Milk', 'Dairy', 'expired', '2026-10-05T17:00:00.000Z', 3.5),
    event('Yogurt', 'Dairy', 'spoiled', '2026-11-02T17:00:00.000Z', 1.25),
    event('Bread', 'Bakery', 'expired', '2026-11-20T17:00:00.000Z', 2),
    event('Soup', '', 'leftovers', '2026-11-27T17:00:00.000Z'),
  ];
  await page.evaluate(([key, value]) => localStorage.setItem(key, value),
    [storageKey, JSON.stringify({ items: [], history: [], discards })]);
  await page.reload();

  await expect(waste(page)).toContainText('$6.75 estimated · 4 discards · 1 without a cost estimate');
  const table = (caption: string) => waste(page).getByRole('table', { name: caption });
  const months = table('By month').getByRole('row');
  await expect(months).toHaveCount(3);
  await expect(months.nth(1)).toHaveText(/Oct 2026\s*1\s*\$3\.50/);
  await expect(months.nth(2)).toHaveText(/Nov 2026\s*3\s*\$3\.25/);
  await expect(table('By category').getByRole('row').nth(1)).toContainText('Dairy');
  await expect(table('By reason').getByRole('row').nth(1)).toContainText('Expired');

  const filters = waste(page).getByRole('group', { name: 'Waste filters' });
  await filters.getByLabel('From').fill('2026-11-01');
  await expect(waste(page)).toContainText('$3.25 estimated · 3 discards');
  await filters.getByLabel('Category').selectOption('Dairy');
  await expect(waste(page)).toContainText('$1.25 estimated · 1 discard');
  await expect(table('Discards').getByRole('row')).toHaveCount(2);
  await expect(table('Discards')).toContainText('Yogurt');

  await filters.getByLabel('Reason').selectOption('leftovers');
  await expect(waste(page)).toContainText('No discards match these filters.');
  await page.getByRole('button', { name: 'Clear filters' }).click();
  await expect(waste(page)).toContainText('$6.75 estimated · 4 discards');
});

test('pantries saved before discard costs existed still load', async ({ page }) => {
  const discards = [event('Milk', 'Dairy', 'expired', '2026-11-20T17:00:00.000Z')];
  await page.evaluate(([key, value]) => localStorage.setItem(key, value),
    [storageKey, JSON.stringify({ items: [], history: [], discards })]);
  await page.reload();
  await expect(page.getByRole('alert')).toHaveCount(0);
  await expect(waste(page).getByRole('table', { name: 'Discards' })).toContainText('Milk');
});
