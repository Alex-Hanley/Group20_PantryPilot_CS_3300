import { expect, test } from '@playwright/test';

test('the shopping list shows a conversion problem and an added extra item', async ({ page, context }) => {
  let lines = [{
    id: 'l1', name: 'cilantro', quantity: 1, unit: 'cup', source: 'plan',
    conversionIssue: 'Cannot convert bunch to cup.', position: 0,
  }];
  await page.route('**/api/**', async route => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    if (path.endsWith('/csrf')) {
      await context.addCookies([{ name: 'XSRF-TOKEN', value: 'test', url: 'http://127.0.0.1:5173' }]);
      return route.fulfill({ json: {} });
    }
    if (path.endsWith('/me')) return route.fulfill({ json: { id: 'u', displayName: 'Ada', household: { id: 'h', name: 'Home' } } });
    if (path === '/api/activity') return route.fulfill({ json: [] });
    if (path === '/api/items') return route.fulfill({ json: [] });
    if (path === '/api/shopping-lists' && request.method() === 'GET') {
      return route.fulfill({ json: { id: 'list', submissionId: null, lines } });
    }
    if (path.endsWith('/lines') && request.method() === 'POST') {
      const body = request.postDataJSON();
      lines = [...lines, {
        id: 'l2', name: body.name, quantity: body.quantity, unit: body.unit, source: 'extra', conversionIssue: null, position: 1,
      }];
      return route.fulfill({ status: 201, json: lines[1] });
    }
    return route.fulfill({ json: {} });
  });

  await page.goto('/?mode=account');
  await page.getByRole('button', { name: 'Shopping list' }).click();
  await expect(page.getByRole('alert').filter({ hasText: 'Cannot convert bunch to cup.' })).toBeVisible();
  await page.getByLabel('Extra item').fill('paper towels');
  await page.getByLabel('Extra quantity').fill('2');
  await page.getByLabel('Extra unit').fill('pack');
  await page.getByRole('button', { name: 'Add extra item' }).click();
  await expect(page.getByRole('heading', { name: '2 pack paper towels' })).toBeVisible();
  await expect(page.getByText('Added by hand')).toBeVisible();
});
