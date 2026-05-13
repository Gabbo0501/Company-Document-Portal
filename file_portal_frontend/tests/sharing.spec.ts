import { test, expect } from '@playwright/test';

test.describe('Sharing & Permissions', () => {
    test.describe.configure({ mode: 'serial' });

    test.beforeEach(async ({ page }) => {
        await page.goto('/ui/');
        await page.getByRole('button', { name: 'Log in' }).click();
        await page.waitForURL('**/realms/**');
        await page.waitForTimeout(1500);
        await page.locator('#username').fill('staff');
        await page.locator('#password').fill('staff');
        await page.getByRole('button', { name: 'Sign In' }).click();
        await expect(page.getByRole('navigation')).toBeVisible({ timeout: 20000 });
    });

    test('Staff can navigate to Shared With Me page', async ({ page }) => {
        await page.getByRole('link', { name: 'Shared With Me' }).click();
        await expect(page.getByRole('heading', { name: /Shared With Me/i })).toBeVisible();
    });

    test('Shared With Me page shows empty state or table', async ({ page }) => {
        await page.getByRole('link', { name: 'Shared With Me' }).click();
        const emptyMessage = page.getByText(/no files shared|non ci sono file/i);
        const table = page.locator('table');
        await expect(emptyMessage.or(table)).toBeVisible();
    });

    test('Owner can access sharing panel from My Files', async ({ page }) => {
        await page.getByRole('link', { name: 'My Files' }).click();
        const link = page.locator('table a').first();

        if (await link.isVisible()) {
            const href = await link.getAttribute('href');
            await page.goto(href!);
            await page.getByRole('button', { name: /Shares/i }).click();
            await expect(page.locator('#collapseShares')).toBeVisible();
        } else {
            test.skip(true, 'No files available in My Files to test sharing panel');
        }
    });

    test('Verify sharing accordion structure', async ({ page }) => {
        await page.getByRole('link', { name: 'My Files' }).click();
        const link = page.locator('table a').first();

        if (await link.isVisible()) {
            const href = await link.getAttribute('href');
            await page.goto(href!);
            const sharesBtn = page.getByRole('button', { name: /Shares/i });
            await expect(sharesBtn).toBeVisible();
        }
    });

    test('Staff UI contains core sharing navigation links', async ({ page }) => {
        const nav = page.getByRole('navigation');
        await expect(nav.getByRole('link', { name: 'My Files' })).toBeVisible();
        await expect(nav.getByRole('link', { name: 'Shared With Me' })).toBeVisible();
    });
});