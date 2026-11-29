import { test, expect, type Page } from '@playwright/test';

const storageKey = 'pantrypilot.inventory.v1';
const saved = (page: Page) => page.evaluate(key => JSON.parse(localStorage.getItem(key)!), storageKey);

async function addItem(page: Page, name: string, quantity: string, bestBy?: string) {
  await page.getByLabel('Name', { exact: true }).fill(name);
  await page.getByLabel('Quantity', { exact: true }).fill(quantity);
  await page.getByLabel('Unit', { exact: true }).fill('each');
  if (bestBy) await page.getByLabel('Best by (optional)').fill(bestBy);
  await page.getByRole('button', { name: 'Add item', exact: true }).click();
}

const queue = (page: Page) => page.getByRole('region', { name: /Action queue/ });
const queueRow = (page: Page, name: string) =>
  queue(page).getByRole('listitem').filter({ has: page.getByRole('heading', { name, exact: true }) });

// Today is 2026-11-28 in the browser for every test.
test.beforeEach(async ({ page }) => {
  await page.clock.setFixedTime(new Date(2026, 10, 28, 12));
  await page.goto('/');
});

test('the queue groups items that need attention and leaves out stable and undated ones', async ({ page }) => {
  await expect(queue(page)).toContainText('Nothing needs attention right now.');
  await addItem(page, 'Milk', '1', '2026-11-27');
  await addItem(page, 'Bread', '1', '2026-11-29');
  await addItem(page, 'Yogurt', '1', '2026-12-02');
  await addItem(page, 'Rice', '1', '2027-01-10');
  await addItem(page, 'Salt', '1');

  const groups = queue(page).locator('.queue-group');
  await expect(groups).toHaveCount(3);
  await expect(groups.nth(0)).toContainText('Expired 1Milk');
  await expect(groups.nth(1)).toContainText('Use now 1Bread');
  await expect(groups.nth(2)).toContainText('Use soon 1Yogurt');
  await expect(queueRow(page, 'Rice')).toHaveCount(0);
  await expect(queueRow(page, 'Salt')).toHaveCount(0);
  await expect(queue(page)).toContainText('1 stable');
});

test('consuming from the queue updates stock, and an empty item leaves the queue', async ({ page }) => {
  await addItem(page, 'Milk', '2', '2026-11-28');
  await page.getByRole('button', { name: 'Consume Milk from queue' }).click();
  await page.getByRole('button', { name: 'Confirm consume Milk' }).click();
  await expect(queueRow(page, 'Milk')).toContainText('1 each · Expires today');
  await expect(page.getByText('Consumed 1 each of Milk', { exact: true })).toBeVisible();

  await page.getByRole('button', { name: 'Consume Milk from queue' }).click();
  await page.getByLabel('Amount of Milk to consume').fill('5');
  await page.getByRole('button', { name: 'Confirm consume Milk' }).click();
  await expect(page.getByRole('alert')).toContainText('Cannot consume more than 1 each of Milk.');
  await page.getByLabel('Amount of Milk to consume').fill('1');
  await page.getByRole('button', { name: 'Confirm consume Milk' }).click();
  await expect(queueRow(page, 'Milk')).toHaveCount(0);
});

test('snoozing hides an item until tomorrow without duplicating it', async ({ page }) => {
  await addItem(page, 'Milk', '1', '2026-11-27');
  await page.getByRole('button', { name: 'Snooze Milk for 1 day' }).click();
  await expect(queueRow(page, 'Milk')).toHaveCount(0);
  await expect(queue(page)).toContainText('1 snoozed until tomorrow');
  await expect(page.getByText('Snoozed Milk until 2026-11-29', { exact: true })).toBeVisible();
  expect((await saved(page)).items[0].snoozedUntil).toBe('2026-11-29');

  await page.reload();
  await expect(queueRow(page, 'Milk')).toHaveCount(0);

  await page.clock.setFixedTime(new Date(2026, 10, 29, 9));
  await page.reload();
  await expect(queueRow(page, 'Milk')).toHaveCount(1);
  await expect(queueRow(page, 'Milk')).toContainText('Expired 2 days ago');
});

test('a snoozed item returns at midnight without a reload', async ({ page }) => {
  await page.clock.install({ time: new Date(2026, 10, 28, 23, 58) });
  await page.reload();
  await addItem(page, 'Milk', '1', '2026-11-27');
  await page.getByRole('button', { name: 'Snooze Milk for 1 day' }).click();
  await expect(queueRow(page, 'Milk')).toHaveCount(0);
  await page.clock.runFor('03:00');
  await expect(queueRow(page, 'Milk')).toHaveCount(1);
});

test('changing the best-by date clears a snooze, but other edits keep it', async ({ page }) => {
  await addItem(page, 'Milk', '1', '2026-11-27');
  await page.getByRole('button', { name: 'Snooze Milk for 1 day' }).click();

  await page.getByRole('button', { name: 'Edit Milk', exact: true }).click();
  await page.getByLabel('Location', { exact: true }).fill('Fridge');
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(queueRow(page, 'Milk')).toHaveCount(0);

  await page.getByRole('button', { name: 'Edit Milk', exact: true }).click();
  await page.getByLabel('Best by (optional)').fill('2026-11-28');
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(queueRow(page, 'Milk')).toContainText('Expires today');
  expect((await saved(page)).items[0]).not.toHaveProperty('snoozedUntil');
});

test('discarding records a structured event that survives a reload', async ({ page }) => {
  await addItem(page, 'Milk', '2', '2026-11-26');
  await page.getByRole('button', { name: 'Discard Milk' }).click();
  await expect(page.getByLabel('Amount of Milk to discard')).toHaveValue('2');
  await page.getByLabel('Amount of Milk to discard').fill('1.5');
  await page.getByLabel('Reason').selectOption('spoiled');
  await page.getByRole('button', { name: 'Confirm discard Milk' }).click();

  await expect(queueRow(page, 'Milk')).toContainText('0.5 each');
  await expect(page.getByText('Discarded 1.5 each of Milk (Spoiled)', { exact: true })).toBeVisible();
  await page.reload();
  const { items, discards } = await saved(page);
  expect(items[0].quantity).toBe(0.5);
  expect(discards).toHaveLength(1);
  expect(discards[0]).toMatchObject({ itemId: items[0].id, itemName: 'Milk', quantity: 1.5, unit: 'each', reason: 'spoiled' });

  await page.getByRole('button', { name: 'Discard Milk' }).click();
  await page.getByRole('button', { name: 'Confirm discard Milk' }).click();
  await expect(queueRow(page, 'Milk')).toHaveCount(0);
  expect((await saved(page)).discards).toHaveLength(2);
});

test('an over-stock discard is rejected without changing storage', async ({ page }) => {
  await addItem(page, 'Milk', '1', '2026-11-26');
  const before = await page.evaluate(key => localStorage.getItem(key), storageKey);
  await page.getByRole('button', { name: 'Discard Milk' }).click();
  await page.getByLabel('Amount of Milk to discard').fill('2');
  await page.getByRole('button', { name: 'Confirm discard Milk' }).click();
  await expect(page.getByRole('alert')).toContainText('Cannot discard more than 1 each of Milk.');
  expect(await page.evaluate(key => localStorage.getItem(key), storageKey)).toBe(before);
});

test('a failed storage write keeps the discard form open and records nothing', async ({ page }) => {
  await addItem(page, 'Milk', '1', '2026-11-26');
  await page.getByRole('button', { name: 'Discard Milk' }).click();
  await page.evaluate(() => { Storage.prototype.setItem = () => { throw new DOMException('Full', 'QuotaExceededError'); }; });
  await page.getByRole('button', { name: 'Confirm discard Milk' }).click();
  await expect(page.getByRole('alert')).toContainText('Could not save changes');
  await expect(page.getByLabel('Amount of Milk to discard')).toBeVisible();
  await expect(page.getByRole('region', { name: 'Activity' }).getByText(/^Discarded/)).toHaveCount(0);
});

test('queue actions are paused while the item is being edited', async ({ page }) => {
  await addItem(page, 'Milk', '1', '2026-11-27');
  await page.getByRole('button', { name: 'Edit Milk', exact: true }).click();
  for (const name of ['Consume Milk from queue', 'Snooze Milk for 1 day', 'Discard Milk']) {
    await expect(page.getByRole('button', { name })).toBeDisabled();
  }
});
