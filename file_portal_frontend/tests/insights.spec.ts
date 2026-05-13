import { test, expect } from '@playwright/test';

test.describe('Insights & Monitoring', () => {
    test.describe.configure({ mode: 'serial' });

    test.beforeEach(async ({ page }) => {
        await page.goto('/ui/');
        await page.getByRole('button', { name: 'Log in' }).click();
        await page.waitForURL('**/realms/**');
        await page.waitForTimeout(1500);
        await page.locator('#username').fill('admin');
        await page.locator('#password').fill('admin');
        await page.getByRole('button', { name: 'Sign In' }).click();
        await expect(page.getByRole('navigation')).toBeVisible();
    });

    test('Navigate to Insights', async ({ page }) => {
        await page.getByRole('link', { name: 'Insights' }).click();
        await expect(page.getByRole('heading', { name: 'Insights', exact: true })).toBeVisible();
    });

    test('Switch to AI Usage view', async ({ page }) => {
        await page.getByRole('link', { name: 'Insights' }).click();
        await page.getByRole('button', { name: /AI Usage/i }).click();
        await expect(page.getByRole('heading', { name: 'Insights', exact: true })).toBeVisible();
    });

    test('Switch to System Status view', async ({ page }) => {
        await page.getByRole('link', { name: 'Insights' }).click();
        await page.getByRole('button', { name: /System Status/i }).click();
        await expect(page.getByRole('button', { name: /Refresh/i })).toBeVisible();
    });

    test('Switch to Observability view', async ({ page }) => {
        await page.getByRole('link', { name: 'Insights' }).click();
        await page.getByRole('button', { name: /Observability/i }).click();
        await expect(page.locator('iframe').first()).toBeVisible({ timeout: 10000 });
    });

    test('Timeline visualization check', async ({ page }) => {
        await page.getByRole('link', { name: 'Files' }).click();
        await page.locator('table a').first().click();
        await page.getByRole('button', { name: /Document Timeline/i }).click();
        await expect(page.locator('#collapseTimeline')).toBeVisible();
    });

    test('Check AI Insights Summary components', async ({ page }) => {
        await page.getByRole('link', { name: 'Insights' }).click();
        await expect(page.locator('.card').first()).toBeVisible();
    });
});