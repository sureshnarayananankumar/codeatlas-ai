import { expect, test } from '@playwright/test';
import { login, mockApi } from './mock-api';

test.skip(!!process.env['E2E_LIVE_URL'], 'mocked suite runs against the local build only');

test('rejects bad credentials with a clear message', async ({ page }) => {
  await mockApi(page);
  await page.goto('/');
  await page.getByLabel('E-mail').fill('demo@codeatlas.dev');
  await page.getByLabel('Password', { exact: true }).fill('wrong');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('alert')).toContainText('Invalid e-mail or password');
});

test('signs in and shows the executive dashboard', async ({ page }) => {
  await mockApi(page);
  await login(page);
  await expect(page.getByText('Public demo')).toBeVisible();
  await expect(page.getByText('issue-triage')).toBeVisible();
  // demo users never see administration
  await expect(page.getByRole('link', { name: 'Administration' })).toHaveCount(0);
});

test('one-click demo opens the dashboard as the restricted demo user', async ({ page }) => {
  await mockApi(page);
  await page.goto('/');
  await page.getByRole('button', { name: /Try the demo/ }).click();
  await expect(page.getByText('Public demo')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Administration' })).toHaveCount(0);
});

test('admin sees administration navigation', async ({ page }) => {
  await mockApi(page, 'ADMIN');
  await login(page);
  await expect(page.getByRole('link', { name: 'Administration' })).toBeVisible();
});

test('RAG answer shows citations and retrieval timings', async ({ page }) => {
  await mockApi(page);
  await login(page);
  await page.getByRole('link', { name: 'RAG search' }).click();
  await page.getByLabel('Question').fill('How do I roll back?');
  await page.getByRole('button', { name: 'Run' }).click();
  await expect(page.getByText('[1] Rolling back a release')).toBeVisible();
  await expect(page.getByText('cited', { exact: true })).toBeVisible();
  await expect(page.getByText(/Reranked by gemini/)).toBeVisible();
});

test('strategy comparison highlights consensus documents', async ({ page }) => {
  await mockApi(page);
  await login(page);
  await page.getByRole('link', { name: 'RAG search' }).click();
  await page.getByLabel('Question').fill('rollback');
  await page.getByRole('radio', { name: 'Compare' }).click().catch(async () => page.getByText('Compare', { exact: true }).click());
  await page.getByRole('button', { name: 'Run' }).click();
  await expect(page.locator('li.agree').first()).toHaveText('Rolling back a release');
  await expect(page.getByRole('heading', { name: 'Hybrid + rerank' })).toBeVisible();
});

test('run detail shows the live trace and lets the user approve', async ({ page }) => {
  await mockApi(page);
  await login(page);
  await page.goto('/#/agents/runs/run-1');
  await expect(page.getByText('classify_issue').first()).toBeVisible();
  await expect(page.getByRole('heading', { name: /Approval required/ })).toBeVisible();
  const req = page.waitForRequest((r) => r.url().endsWith('/api/agents/approvals/ap-1') && r.method() === 'POST');
  await page.getByRole('button', { name: 'Approve' }).click();
  expect((await req).postDataJSON().approve).toBe(true);
});

test('theme toggle switches to dark mode', async ({ page }) => {
  await mockApi(page);
  await login(page);
  const before = await page.evaluate(() => document.documentElement.dataset['theme']);
  await page.getByRole('button', { name: /Switch to (dark|light) theme/ }).click();
  // the theme is applied by a signal effect after change detection, so wait for it instead of reading immediately
  await expect(page.locator('html')).toHaveAttribute('data-theme', before === 'dark' ? 'light' : 'dark');
});
