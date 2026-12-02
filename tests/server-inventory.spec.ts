import { test, expect } from '@playwright/test';

test('server inventory persists changes, preserves conflicting drafts, and handles expired sessions', async ({ page, context }) => {
  let item: any = null;
  let conflict = false;
  let expired = false;
  let message = '';
  await page.route('**/api/**', async route => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    if (path.endsWith('/csrf')) {
      await context.addCookies([{ name: 'XSRF-TOKEN', value: 'test', url: 'http://127.0.0.1:5173' }]);
      return route.fulfill({ json: {} });
    }
    if (path.endsWith('/me')) return route.fulfill({ json: { id: 'u', displayName: 'Alex', household: { id: 'h', name: 'Home' } } });
    if (expired) return route.fulfill({ status: 401, json: {} });
    if (path === '/api/activity') return route.fulfill({ json: message ? [{ id: 'a', message, actorName: 'Alex', time: '2026-11-01T12:00:00Z' }] : [] });
    if (request.method() === 'GET') return route.fulfill({ json: item ? [item] : [] });
    expect(request.headers()['x-xsrf-token']).toBe('test');
    if (request.method() === 'POST' && path === '/api/items') item = { ...request.postDataJSON(), id: 'i', version: 0 };
    if (path.endsWith('/consume')) { item.quantity -= request.postDataJSON().amount; item.version++; message = 'Consumed Rice'; }
    if (request.method() === 'PUT') {
      expect(request.postDataJSON().version).toBe(1);
      if (conflict) return route.fulfill({ status: 409, json: { detail: 'Item changed. Refresh and retry.' } });
      item = { ...item, ...request.postDataJSON().item, version: item.version + 1 };
    }
    return route.fulfill({ json: item });
  });
  await page.goto('/?mode=account');
  await page.getByLabel('Name', { exact: true }).fill('Rice');
  await page.getByLabel('Quantity', { exact: true }).fill('2.5');
  await page.getByLabel('Unit', { exact: true }).fill('kg');
  await page.getByLabel('Location', { exact: true }).fill('Shelf');
  await page.getByRole('button', { name: 'Add item', exact: true }).click();
  await expect(page.getByText('2.5 kg · Shelf')).toBeVisible();
  await page.getByLabel('Consume amount for Rice').fill('0.5');
  await page.getByRole('button', { name: 'Consume', exact: true }).click();
  await expect(page.getByText('2 kg · Shelf')).toBeVisible();
  await expect(page.getByText('Alex: Consumed Rice')).toBeVisible();
  await page.reload();
  await expect(page.getByText('2 kg · Shelf')).toBeVisible();
  expect(await page.evaluate(() => localStorage.length)).toBe(0);
  await page.getByRole('button', { name: 'Edit', exact: true }).click();
  await page.getByLabel('Name', { exact: true }).fill('Brown rice');
  conflict = true;
  await page.getByRole('button', { name: 'Save item' }).click();
  await expect(page.getByLabel('Name', { exact: true })).toHaveValue('Brown rice');
  await expect(page.getByRole('button', { name: 'Save item' })).toBeDisabled();
  await page.getByRole('button', { name: 'Cancel edit' }).click();
  expired = true;
  await page.getByRole('button', { name: 'Refresh inventory' }).click();
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
});
