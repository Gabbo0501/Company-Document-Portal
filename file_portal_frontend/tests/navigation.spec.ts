import { test, expect } from '@playwright/test';

test.describe('Navigation and Core Features', () => {

    test('Manager user can view Department Files', async ({ page }) => {
        await page.goto('/ui/');
        await page.getByRole('button', { name: 'Log in' }).click();

        await page.locator('#username').fill('manager');
        await page.locator('#password').fill('manager');
        await page.getByRole('button', { name: 'Sign In' }).click();

        await page.waitForURL('**/ui/**', { timeout: 15000 });

        await page.getByRole('link', { name: 'Department Files' }).click();
        await expect(page.getByRole('heading', { name: 'Department Files' })).toBeVisible();

        const tableOrEmptyState = page.locator('table, .text-center:has-text("No files")').first();
        await expect(tableOrEmptyState).toBeVisible({ timeout: 10000 });
    });

});