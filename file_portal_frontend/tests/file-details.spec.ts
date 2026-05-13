import { test, expect } from '@playwright/test';

test.describe('File Details', () => {
    test.describe.configure({ mode: 'serial' });

    test.beforeEach(async ({ page }) => {
        await page.goto('/ui/');
        await page.getByRole('button', { name: 'Log in' }).click();
        await page.waitForURL('**/realms/**');
        await page.waitForTimeout(1500);
        await page.locator('#username').fill('staff');
        await page.locator('#password').fill('staff');
        await page.getByRole('button', { name: 'Sign In' }).click();
        await expect(page.getByRole('navigation')).toBeVisible();
    });

    test('View file metadata', async ({ page }) => {
        await page.getByRole('link', { name: 'My Files' }).click();
        await page.locator('table a').first().click();
        await expect(page.getByRole('heading', { name: /File Details/i })).toBeVisible();
    });

    test('Update filename', async ({ page }) => {
        await page.getByRole('link', { name: 'My Files' }).click();
        await page.locator('table a').first().click();
        const input = page.locator('input').first();
        await input.fill(`Updated_${Date.now()}`);
        await page.waitForTimeout(500);
        await input.press('Enter');
        await expect(page.getByText(/updated|success/i)).toBeVisible();
    });

    test('Expand AI Analysis accordion', async ({ page }) => {
        await page.getByRole('link', { name: 'My Files' }).click();
        await page.locator('table a').first().click();
        await page.getByRole('button', { name: /AI Analysis/i }).click();
        await expect(page.locator('#collapseAiAnalysis')).toBeVisible();
    });

    test('Expand Q&A accordion', async ({ page }) => {
        await page.getByRole('link', { name: 'My Files' }).click();
        await page.locator('table a').first().click();
        await page.getByRole('button', { name: /Ask AI about/i }).click();
        await expect(page.locator('#collapseAiQa')).toBeVisible();
    });

    test('Download file action', async ({ page }) => {
        await page.getByRole('link', { name: 'My Files' }).click();
        await page.locator('table a').first().click();
        const downloadPromise = page.waitForEvent('download');
        await page.getByRole('button', { name: /Download/i }).first().click();
        const download = await downloadPromise;
        expect(download.suggestedFilename()).toBeTruthy();
    });
});