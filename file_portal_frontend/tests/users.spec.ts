import { test, expect } from '@playwright/test';

test.describe('User Management', () => {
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

    test('Navigate to Users list', async ({ page }) => {
        await page.getByRole('link', { name: 'Users' }).click();
        await expect(page.locator('table')).toBeVisible();
    });

    test('Create user form enables submit when required fields are filled', async ({ page }) => {
        await page.goto('/ui/users/create');
        const id = Date.now();
        await page.locator('input').nth(0).fill(`Test User ${id}`);
        await page.getByPlaceholder('Keycloak username').fill(`test${id}`);
        await page.locator('input[type="email"]').fill(`test${id}@example.com`);
        await page.locator('input[type="password"]').fill('password123');
        await page.locator('input').nth(4).fill('Test Org');
        await expect(page.getByRole('button', { name: 'Create user' })).toBeEnabled();
    });

    test('Validation: cannot create without email', async ({ page }) => {
        await page.goto('/ui/users/create');
        await page.locator('input').nth(0).fill('No Email');
        await expect(page.getByRole('button', { name: 'Create user' })).toBeDisabled();
    });

    test('Search user in table', async ({ page }) => {
        await page.getByRole('link', { name: 'Users' }).click();
        const search = page.getByPlaceholder(/search/i);
        if (await search.isVisible()) {
            await search.fill('admin');
            await expect(page.locator('tbody tr')).toContainText('admin');
        }
    });
});