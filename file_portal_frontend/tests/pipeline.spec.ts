import { test, expect } from '@playwright/test';

test.describe('Background Processing & Pipeline Observability', () => {

    test('Admin can view Processing Events on a file', async ({ page }) => {
        await page.goto('/ui/');
        await page.getByRole('button', { name: 'Log in' }).click();
        await page.waitForTimeout(1500);

        await page.locator('#username').fill('admin');
        await page.locator('#password').fill('admin');
        await page.getByRole('button', { name: 'Sign In' }).click();
        await expect(page.getByRole('navigation')).toBeVisible();

        await page.getByRole('link', { name: 'Files' }).click();
        await page.locator('table a').first().click();

        await page.getByRole('button', { name: /Pipeline events/i }).click();

        const eventsTable = page.locator('#collapseProcessingEvents table');
        const emptyMsg = page.getByText('No processing events match');
        await expect(eventsTable.or(emptyMsg)).toBeVisible();
    });
});