import { test, expect } from '@playwright/test';

test('a user can join a household with an invite code', async ({ page }) => {
  let user = { id: 'u1', email: 'guest@example.com', displayName: 'Guest', household: null as null | { id: string; name: string; role: 'OWNER' | 'MEMBER' } };
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname;
    if (path.endsWith('/csrf')) {
      await page.context().addCookies([{ name: 'XSRF-TOKEN', value: 'test-csrf', url: 'http://127.0.0.1:5173' }]);
      return route.fulfill({ json: {} });
    }
    if (route.request().method() !== 'GET') expect(route.request().headers()['x-xsrf-token']).toBeTruthy();
    if (path === '/api/auth/me') return route.fulfill({ json: user });
    if (path === '/api/households/join') {
      expect(route.request().postDataJSON()).toEqual({ code: 'JOIN-ME' });
      user = { ...user, household: { id: 'h1', name: 'Shared home', role: 'MEMBER' } };
      return route.fulfill({ json: user.household });
    }
    if (path === '/api/households/current') return route.fulfill({ json: { ...user.household, members: [{ userId: 'u1', displayName: 'Guest', role: 'MEMBER' }] } });
    return route.fulfill({ json: [] });
  });
  await page.goto('/?mode=account');
  await page.getByLabel('Invite code').fill(' JOIN-ME ');
  await page.getByRole('button', { name: 'Join household' }).click();
  await expect(page.getByRole('heading', { name: 'Household', exact: true })).toBeVisible();
  await expect(page.getByText('Shared home · Member')).toBeVisible();
});