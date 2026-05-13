import { test, expect } from '@playwright/test';

test.describe('File Upload', () => {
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

    test('Upload page renders', async ({ page }) => {
        await page.getByRole('link', { name: 'Upload' }).click();
        await expect(page.getByText(/Drag and drop/i)).toBeVisible();
    });

    test('Selecting a file enables upload controls', async ({ page }) => {
        await page.getByRole('link', { name: 'Upload' }).click();
        await page.locator('input[type="file"]').setInputFiles({
            name: 'test.pdf',
            mimeType: 'application/pdf',
            buffer: Buffer.from('test content')
        });
        await expect(page.getByText('Selected file')).toBeVisible();
        await expect(page.getByText('test.pdf')).toBeVisible();
        await expect(page.getByRole('button', { name: /Start Upload/i })).toBeEnabled();
    });

    test('Navigate to My Files after upload', async ({ page }) => {
        await page.getByRole('link', { name: 'My Files' }).click();
        await expect(page.locator('table')).toBeVisible();
    });
});