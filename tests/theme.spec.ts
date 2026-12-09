import { test, expect, type Page } from '@playwright/test';

const background = (page: Page) => page.evaluate(() => getComputedStyle(document.documentElement).backgroundColor);
const light = 'rgb(244, 245, 239)';
const dark = 'rgb(18, 25, 21)';

test.beforeEach(async ({ page }) => {
  // Signed-out account mode: the account bar (and the theme picker) renders on the sign-in screen.
  await page.route('**/api/**', route => route.fulfill({ status: 401 }));
});

test('theme picker switches palettes and remembers the choice', async ({ page }) => {
  await page.emulateMedia({ colorScheme: 'light' });
  await page.goto('/?mode=account');
  const picker = page.getByLabel('Theme preference');
  await expect(picker).toHaveValue('system');
  expect(await background(page)).toBe(light);

  await picker.selectOption('dark');
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  expect(await background(page)).toBe(dark);

  await page.reload();
  await expect(page.getByLabel('Theme preference')).toHaveValue('dark');
  expect(await background(page)).toBe(dark);

  await page.getByLabel('Theme preference').selectOption('system');
  await expect(page.locator('html')).not.toHaveAttribute('data-theme', /.*/);
  expect(await background(page)).toBe(light);
});

test('system theme follows the OS, and an explicit light choice overrides it', async ({ page }) => {
  await page.emulateMedia({ colorScheme: 'dark' });
  await page.goto('/?mode=account');
  await expect(page.getByLabel('Theme preference')).toHaveValue('system');
  expect(await background(page)).toBe(dark);

  await page.getByLabel('Theme preference').selectOption('light');
  expect(await background(page)).toBe(light);
});
