import { test, expect } from '@playwright/test';

test('registration, household creation, session reload and logout', async ({ page }) => {
  let user: object | null = null;
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname;
    if (path === '/api/items' || path === '/api/activity') return route.fulfill({ json: [] });
    if (path.endsWith('/csrf')) {
      await page.context().addCookies([{ name: 'XSRF-TOKEN', value: 'test-csrf', url: 'http://127.0.0.1:5173' }]);
      return route.fulfill({ json: {} });
    }
    if (route.request().method() !== 'GET') expect(route.request().headers()['x-xsrf-token']).toBe('test-csrf');
    if (path.endsWith('/register')) {
      expect(route.request().postDataJSON()).toMatchObject({ email: 'alex@example.com', displayName: 'Alex' });
      user = { id: 'u1', email: 'alex@example.com', displayName: 'Alex', household: null };
      return route.fulfill({ json: user });
    }
    if (path === '/api/households') {
      user = { ...user, household: { id: 'h1', name: 'Home', role: 'OWNER' } };
      return route.fulfill({ json: { id: 'h1' } });
    }
    if (path.endsWith('/logout')) { user = null; return route.fulfill({ status: 204 }); }
    return user ? route.fulfill({ json: user }) : route.fulfill({ status: 401 });
  });
  await page.goto('/?mode=account');
  await page.getByRole('button', { name: 'Create an account', exact: true }).click();
  await page.getByLabel('Display name').fill('Alex');
  await page.getByLabel('Email', { exact: true }).fill('alex@example.com');
  await page.getByLabel('Password', { exact: true }).fill('example-password');
  await page.getByRole('button', { name: 'Register', exact: true }).click();
  await page.getByLabel('Household name').fill('Home');
  await page.getByRole('button', { name: 'Create household', exact: true }).click();
  await expect(page.getByText('Alex · Home')).toBeVisible();
  await page.reload();
  await expect(page.getByText('Alex · Home')).toBeVisible();
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page.getByRole('heading', { name: 'Sign in', exact: true })).toBeVisible();
});

test('invalid login displays the server error and keeps the form usable', async ({ page }) => {
  await page.route('**/api/**', async route => {
    if (route.request().url().endsWith('/csrf')) {
      await page.context().addCookies([{ name: 'XSRF-TOKEN', value: 'csrf', url: 'http://127.0.0.1:5173' }]);
      return route.fulfill({ json: {} });
    }
    return route.fulfill({ status: 401, json: { detail: 'Invalid email or password.' } });
  });
  await page.goto('/?mode=account');
  await page.getByLabel('Email', { exact: true }).fill('alex@example.com');
  await page.getByLabel('Password', { exact: true }).fill('wrong-password');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('Invalid email or password.');
  await expect(page.getByRole('button', { name: 'Sign in', exact: true })).toBeEnabled();
});
