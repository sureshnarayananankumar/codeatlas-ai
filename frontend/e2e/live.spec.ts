import { expect, test } from '@playwright/test';

/**
 * Smoke test against the real deployment:
 *   E2E_LIVE_URL=https://<frontend> npx playwright test live              (one-click demo)
 *   E2E_LIVE_URL=... E2E_EMAIL=... E2E_PASSWORD=... npx playwright test live (password sign-in)
 */
const live = process.env['E2E_LIVE_URL'];
test.skip(!live, 'set E2E_LIVE_URL to run against a deployment');
test.setTimeout(180_000);

test('live: sign in, ask a cited question, open benchmarks', async ({ page }) => {
  await page.goto('/');
  if (process.env['E2E_PASSWORD']) {
    await page.getByLabel('E-mail').fill(process.env['E2E_EMAIL'] ?? '');
    await page.getByLabel('Password', { exact: true }).fill(process.env['E2E_PASSWORD']);
    await page.getByRole('button', { name: 'Sign in' }).click();
  } else {
    await page.getByRole('button', { name: /Try the demo/ }).click();
  }
  await expect(page.getByRole('heading', { name: 'Executive dashboard' })).toBeVisible({ timeout: 120_000 });
  await page.getByRole('link', { name: 'RAG search' }).click();
  await page.getByLabel('Question').fill('What HTTP status is returned when the rate limit is exceeded?');
  await page.getByRole('button', { name: 'Run' }).click();
  await expect(page.getByRole('heading', { name: 'Citations' })).toBeVisible({ timeout: 90_000 });
  await expect(page.getByText('Service API rate limits').first()).toBeVisible();
  await page.getByRole('link', { name: 'RAG evaluation' }).click();
  await expect(page.getByText(/labelled queries/)).toBeVisible({ timeout: 30_000 });
});
