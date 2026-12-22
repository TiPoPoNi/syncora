import { test, expect } from '@playwright/test';

const TEST_USERNAME = process.env.E2E_USERNAME || 'admin';
const TEST_PASSWORD = process.env.E2E_PASSWORD || 'admin';

const VIEWPORTS = [
  { name: 'desktop-fhd', width: 1920, height: 1080 },
  { name: 'desktop-1440', width: 1440, height: 900 },
  { name: 'laptop-1366', width: 1366, height: 768 },
  { name: 'tablet-landscape', width: 1024, height: 768 },
  { name: 'tablet-portrait', width: 768, height: 1024 },
  { name: 'mobile-390', width: 390, height: 844 },
  { name: 'mobile-360', width: 360, height: 800 },
];

async function signIn(page: any) {
  await page.goto('/#/login');
  await page.locator('#employee-identifier').fill(TEST_USERNAME);
  await page.locator('#account-password').fill(TEST_PASSWORD);
  await page.getByRole('button', { name: /Sign In to Workspace/i }).click();
  await expect(page).toHaveURL(/#\/(dashboard)?$/);
  await expect(page.getByText(/Projects/i).first()).toBeVisible({ timeout: 15_000 });
}

test.describe('SYNCORA Full-Stack End-to-End Verification', () => {
  test('authenticated project, task dependency, worker assignment, CPM schedule & offline fallback flow', async ({ page }) => {
    await signIn(page);

    const uniqueSuffix = Date.now().toString().slice(-6);
    const projectName = `E2E Mission ${uniqueSuffix}`;
    const taskOneName = `Architecture Spec ${uniqueSuffix}`;
    const taskTwoName = `API Rollout ${uniqueSuffix}`;

    // 1. Create a real project
    await page.goto('/#/projects');
    await page.locator('#new-project-btn').click();
    await page.locator('#modal-project-name').fill(projectName);
    await page.locator('#modal-project-start-date').fill('2026-12-01');
    await page.locator('#modal-project-deadline').fill('2027-01-30');
    await page.getByRole('button', { name: /^Create Project$/i }).click();
    await expect(page.getByText(projectName).first()).toBeVisible({ timeout: 12_000 });

    // 2. Create two tasks in the new project
    await page.goto('/#/tasks');
    await page.getByRole('button', { name: /Create New Task/i }).click();
    await page.getByLabel('Task Name', { exact: true }).fill(taskOneName);
    await page.getByLabel('Project', { exact: true }).selectOption({ label: projectName });
    const workerSelect = page.getByLabel('Assigned Worker', { exact: true });
    const workerOptions = await workerSelect.locator('option').allTextContents();
    if (workerOptions.length > 1) {
      await workerSelect.selectOption({ index: 1 });
    }
    await page.getByRole('button', { name: /^Create Task$/i }).click();
    await expect(page.getByText(taskOneName).first()).toBeVisible({ timeout: 12_000 });

    await page.getByRole('button', { name: /Create New Task/i }).click();
    await page.getByLabel('Task Name', { exact: true }).fill(taskTwoName);
    await page.getByLabel('Project', { exact: true }).selectOption({ label: projectName });
    await page.getByRole('button', { name: /^Create Task$/i }).click();
    await expect(page.getByText(taskTwoName).first()).toBeVisible({ timeout: 12_000 });

    // 3. Configure dependency on Task Two -> Predecessor: Task One
    await page.getByRole('button', { name: new RegExp(`Inspect dependencies for ${taskTwoName}`) }).click();
    const predSelect = page.getByLabel('Select predecessor task to add', { exact: true });
    await expect(predSelect).toBeVisible({ timeout: 10_000 });
    await predSelect.selectOption({ index: 1 });
    await page.getByRole('button', { name: /^Add Predecessor$/i }).click();
    await expect(page.getByText(taskOneName).first()).toBeVisible({ timeout: 10_000 });
    await page.keyboard.press('Escape');

    // 4. Navigate to Schedule, select project, recalculate CPM & verify Gantt + Critical Path
    await page.goto('/#/schedule');
    const projDropdown = page.locator('select').first();
    await expect(projDropdown).toBeVisible({ timeout: 10_000 });
    await projDropdown.selectOption({ label: projectName });
    await page.getByRole('button', { name: /Recalculate Schedule/i }).click();
    await expect(page.getByText(taskOneName).first()).toBeVisible({ timeout: 12_000 });
    await expect(page.getByText(taskTwoName).first()).toBeVisible({ timeout: 12_000 });

    // Switch to Critical Path and Resources tabs
    await page.getByRole('button', { name: /Critical Path/i }).click();
    await expect(page.getByText(taskOneName).first()).toBeVisible({ timeout: 8_000 });
    await page.getByRole('button', { name: /Resources/i }).click();

    // 5. Verify Backend Unavailable Banner (no silent mock fallback in non-demo mode)
    await page.route('**/api/dashboard', (route) => route.abort('connectionrefused'));
    await page.goto('/#/');
    await expect(page.getByText(/Backend API Unreachable|Retry Connection/i).first()).toBeVisible({ timeout: 12_000 });
    await page.unroute('**/api/dashboard');

    // 6. Visit Settings & Sign Out via header profile menu cleanly
    await page.goto('/#/settings');
    await expect(page.getByText(/Preferences|Profile|Security/i).first()).toBeVisible({ timeout: 10_000 });
    await page.locator('header button').last().click();
    await page.getByRole('button', { name: /Sign Out/i }).first().click();
    await expect(page).toHaveURL(/#\/login/);
  });

  test('verifies zero unintended horizontal overflow across desktop, tablet, and mobile viewports', async ({ page }) => {
    await signIn(page);

    for (const vp of VIEWPORTS) {
      await page.setViewportSize({ width: vp.width, height: vp.height });
      for (const route of ['/#/', '/#/projects', '/#/tasks', '/#/schedule', '/#/workers']) {
        await page.goto(route);
        await page.waitForLoadState('networkidle');
        const overflow = await page.evaluate(() => {
          return document.documentElement.scrollWidth - window.innerWidth;
        });
        expect(overflow, `Overflow on ${route} at ${vp.name} (${vp.width}x${vp.height})`).toBeLessThanOrEqual(4);
      }
    }
  });
});
