import { test, expect, type Page } from '@playwright/test';

const storageKey = 'pantrypilot.inventory.v1';

async function addItem(page: Page, name: string, bestBy?: string) {
  await page.getByLabel('Name', { exact: true }).fill(name);
  await page.getByLabel('Quantity', { exact: true }).fill('1');
  await page.getByLabel('Unit', { exact: true }).fill('each');
  if (bestBy) await page.getByLabel('Best by (optional)').fill(bestBy);
  await page.getByRole('button', { name: 'Add item', exact: true }).click();
}

const row = (page: Page, name: string) =>
  page.getByRole('region', { name: 'Inventory' }).getByRole('listitem').filter({ has: page.getByRole('heading', { name, exact: true }) });

// Freeze the browser clock at midday on 2026-11-28 so statuses do not depend on the real date.
test.beforeEach(async ({ page }) => {
  await page.clock.setFixedTime(new Date(2026, 10, 28, 12));
  await page.goto('/');
});

test('items are labelled by how close their best-by date is', async ({ page }) => {
  await addItem(page, 'Milk', '2026-11-27');
  await addItem(page, 'Bread', '2026-11-28');
  await addItem(page, 'Yogurt', '2026-12-01');
  await addItem(page, 'Rice', '2026-12-06');
  await addItem(page, 'Salt');

  await expect(row(page, 'Milk')).toContainText('Expired Expired yesterday · Best by 2026-11-27');
  await expect(row(page, 'Bread')).toContainText('Use now Expires today');
  await expect(row(page, 'Yogurt')).toContainText('Use soon Expires in 3 days');
  await expect(row(page, 'Rice')).toContainText('Stable Expires in 8 days');
  await expect(row(page, 'Salt')).not.toContainText('Best by');
});

test('the best-by date persists across reloads and statuses follow the clock', async ({ page }) => {
  await addItem(page, 'Yogurt', '2026-12-01');
  const saved = await page.evaluate(key => JSON.parse(localStorage.getItem(key)!), storageKey);
  expect(saved.items[0].expiresOn).toBe('2026-12-01');

  await page.clock.setFixedTime(new Date(2026, 10, 30, 12));
  await page.reload();
  await expect(row(page, 'Yogurt')).toContainText('Use now Expires tomorrow');
});

test('editing keeps, changes, and clears the best-by date', async ({ page }) => {
  await addItem(page, 'Yogurt', '2026-12-01');
  await page.getByRole('button', { name: 'Edit Yogurt', exact: true }).click();
  await expect(page.getByLabel('Best by (optional)')).toHaveValue('2026-12-01');

  await page.getByLabel('Best by (optional)').fill('2026-11-29');
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(row(page, 'Yogurt')).toContainText('Use now Expires tomorrow');

  await page.getByRole('button', { name: 'Edit Yogurt', exact: true }).click();
  await page.getByLabel('Best by (optional)').fill('');
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(row(page, 'Yogurt')).not.toContainText('Best by');
  const saved = await page.evaluate(key => JSON.parse(localStorage.getItem(key)!), storageKey);
  expect(saved.items[0]).not.toHaveProperty('expiresOn');
});

test('pantries saved before best-by dates existed still load', async ({ page }) => {
  const legacy = { items: [{ id: '1', name: 'Salt', quantity: 2, unit: 'kg', category: '', location: 'Pantry' }], history: [] };
  await page.evaluate(([key, value]) => localStorage.setItem(key, value), [storageKey, JSON.stringify(legacy)]);
  await page.reload();
  await expect(page.getByRole('alert')).toHaveCount(0);
  await expect(row(page, 'Salt')).toContainText('2 kg');
  await expect(row(page, 'Salt')).not.toContainText('Best by');
});
