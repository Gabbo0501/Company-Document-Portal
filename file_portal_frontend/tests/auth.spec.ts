import { test, expect } from '@playwright/test';

test.describe('Authentication and Authorization', () => {

    test('User can log in as Admin', async ({ page }) => {
        await page.goto('/ui/');

        await expect(page.getByRole('heading', { name: 'WA2 Files' })).toBeVisible();

        await page.getByRole('button', { name: 'Log in' }).click();

        await page.locator('#username').fill('admin');
        await page.locator('#password').fill('admin');

        await page.getByRole('button', { name: 'Sign In' }).click();

        await page.waitForURL('**/ui/**', { timeout: 15000 });

        await expect(page.getByRole('navigation')).toBeVisible();
        await expect(page.getByRole('link', { name: 'Files', exact: true })).toBeVisible();
        await expect(page.getByText('ADMIN', { exact: false })).toBeVisible();
    });

    test('User can log in as Manager and sees correct menu', async ({ page }) => {
        await page.goto('/ui/');
        await page.getByRole('button', { name: 'Log in' }).click();

        await page.locator('#username').fill('manager');
        await page.locator('#password').fill('manager');
        await page.getByRole('button', { name: 'Sign In' }).click();

        await page.waitForURL('**/ui/**', { timeout: 15000 });

        await expect(page.getByText('MANAGER', { exact: false })).toBeVisible();

        await expect(page.getByRole('link', { name: 'Department Files' })).toBeVisible();
        await expect(page.getByRole('link', { name: 'Upload' })).toBeVisible();

        await expect(page.getByRole('link', { name: 'Users' })).not.toBeVisible();
    });

    test('User can log in as Staff and sees correct menu', async ({ page }) => {
        await page.goto('/ui/');
        await page.getByRole('button', { name: 'Log in' }).click();

        await page.locator('#username').fill('staff');
        await page.locator('#password').fill('staff');
        await page.getByRole('button', { name: 'Sign In' }).click();

        await page.waitForURL('**/ui/**', { timeout: 15000 });

        await expect(page.getByText('STAFF', { exact: false })).toBeVisible();

        await expect(page.getByRole('link', { name: 'Shared With Me' })).toBeVisible();

        await expect(page.getByRole('link', { name: 'Department Files' })).not.toBeVisible();
        await expect(page.getByRole('link', { name: 'Insights' })).not.toBeVisible();
    });

});