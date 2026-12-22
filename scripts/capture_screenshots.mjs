import fs from 'fs';
import path from 'path';
import { createRequire } from 'module';

const require = createRequire(new URL('../frontend/package.json', import.meta.url));
const { chromium } = require('@playwright/test');

const BASE_URL = process.env.SCREENSHOT_BASE_URL || 'http://127.0.0.1:4174';
const SCREENSHOT_DIR = path.resolve(process.cwd(), 'docs/screenshots');
const ASSET_DIR = path.resolve(process.cwd(), 'docs/assets');

fs.mkdirSync(SCREENSHOT_DIR, { recursive: true });
fs.mkdirSync(ASSET_DIR, { recursive: true });

async function settlePage(page) {
  await page.waitForLoadState('networkidle');
  await page.evaluate(async () => {
    if (document.fonts && document.fonts.ready) {
      await document.fonts.ready;
    }
  });
  await page.waitForTimeout(550);
}

async function capture(page, filename, fullPage = false) {
  await settlePage(page);
  const outPath = path.join(SCREENSHOT_DIR, filename);
  await page.screenshot({ path: outPath, fullPage });
  console.log(`Captured ${filename}`);
  return outPath;
}

async function clickSidebarLink(page, textRegex) {
  const link = page.locator('aside a, nav a').filter({ hasText: textRegex }).first();
  if (await link.count()) {
    await link.click();
    await settlePage(page);
    return true;
  }
  return false;
}

async function run() {
  const browser = await chromium.launch({ headless: true });
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 1 });
  const page = await context.newPage();

  const errors = [];
  page.on('pageerror', (err) => errors.push(`pageerror: ${err.message}`));

  // 1. Login page
  await page.goto(`${BASE_URL}/#/login`);
  await capture(page, '01-login.png');

  // Sign in using synthetic demo admin account
  await page.locator('#employee-identifier').fill('NEX-EMP-0001');
  await page.locator('#account-password').fill('admin');
  await page.getByRole('button', { name: /Sign In to Workspace/i }).click();
  await page.waitForSelector('aside', { timeout: 15000 });
  await settlePage(page);

  // 2. Executive Dashboard
  await capture(page, '02-executive-dashboard.png');

  // 2b. Notifications dropdown panel on Dashboard
  const notifBtn = page.locator('header button:has(svg.lucide-bell)').first();
  if (await notifBtn.count()) {
    await notifBtn.click();
    await page.waitForTimeout(350);
    await capture(page, '23-notifications.png');
    await notifBtn.click();
    await page.waitForTimeout(200);
  }

  // 3. Projects Overview + Create Modal
  await clickSidebarLink(page, /^Projects$/i);
  await capture(page, '03-projects-overview.png');

  const newProjBtn = page.locator('#new-project-btn');
  if (await newProjBtn.count()) {
    await newProjBtn.click();
    await page.waitForTimeout(250);
    await capture(page, '04-create-project.png');
    await page.keyboard.press('Escape');
  }

  // 4. Tasks Management + Dependencies Modal
  await clickSidebarLink(page, /^Tasks$/i);
  await capture(page, '05-task-management.png');

  const depBtn = page.locator('button[title*="Inspect dependencies"]').first();
  if (await depBtn.count()) {
    await depBtn.click();
    await page.waitForTimeout(450);
    await capture(page, '06-task-dependencies.png');
    await page.keyboard.press('Escape');
  }

  // 5. Schedule: Gantt, Critical Path, Delay Impact, Resources
  await clickSidebarLink(page, /^Schedule$/i);
  const compactBtn = page.getByRole('button', { name: /^Compact$/i }).first();
  if (await compactBtn.count()) {
    await compactBtn.click();
    await page.waitForTimeout(250);
  }
  await capture(page, '07-gantt-chart.png');

  for (const [labelRegex, fname] of [
    [/Critical Path/i, '08-critical-path.png'],
    [/Delay Impact/i, '09-delay-impact.png'],
    [/Resources/i, '10-resource-conflicts.png'],
  ]) {
    const tab = page.getByRole('button', { name: labelRegex }).first();
    if (await tab.count()) {
      await tab.click();
      await capture(page, fname);
    }
  }

  // 6. Schedule Optimization
  await clickSidebarLink(page, /^Optimization$/i);
  await capture(page, '11-schedule-optimization.png');

  // 7. People & Resources
  await clickSidebarLink(page, /^Clients$/i);
  await capture(page, '12-clients-directory.png');

  await clickSidebarLink(page, /^Workers$/i);
  await capture(page, '13-workforce-management.png');

  await clickSidebarLink(page, /^Vendors$/i);
  await capture(page, '14-vendor-management.png');

  await clickSidebarLink(page, /^Organization$/i);
  await capture(page, '21-organization-management.png');

  // 8. Insights & Operations
  await clickSidebarLink(page, /^Analytics$/i);
  await capture(page, '17-portfolio-analytics.png');

  await clickSidebarLink(page, /ML Delay Risk/i);
  await capture(page, '18-ml-delay-risk.png');

  await clickSidebarLink(page, /Cost & Budget/i);
  await capture(page, '15-budget-management.png');

  await clickSidebarLink(page, /Deliverables & Approvals/i);
  await capture(page, '16-deliverables-approvals.png');

  await clickSidebarLink(page, /Integrations & APIs/i);
  await capture(page, '20-integrations-apis.png');

  await clickSidebarLink(page, /Ai Assistant|AI Assistant/i);
  await capture(page, '19-ai-assistant.png');

  const whatIfBtn = page.getByRole('button', { name: /What-If Simulation/i }).first();
  if (await whatIfBtn.count()) {
    await whatIfBtn.click();
    await page.waitForTimeout(350);
    await capture(page, '28-what-if-simulation.png');
    const closeBtn = page.locator('.fixed.inset-0 button').filter({ hasText: /Cancel|Close|✕/i }).first();
    if (await closeBtn.count()) {
      await closeBtn.click();
    } else {
      await page.locator('.fixed.inset-0 button').first().click();
    }
    await page.waitForTimeout(250);
  }

  // 9. Settings
  await page.goto(`${BASE_URL}/#/settings`);
  await capture(page, '22-settings-preferences.png');

  // 10. Mobile Responsive Captures (390x844)
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto(`${BASE_URL}/#/`);
  await page.waitForSelector('text=Nexora Technologies', { timeout: 10000 });
  await capture(page, '24-mobile-dashboard.png');

  await page.goto(`${BASE_URL}/#/projects`);
  await capture(page, '25-mobile-projects.png');

  await page.goto(`${BASE_URL}/#/tasks`);
  await capture(page, '26-mobile-tasks.png');

  await page.goto(`${BASE_URL}/#/schedule`);
  await capture(page, '27-mobile-schedule.png');

  // 11. Compose authentic hero assets from real captured screenshots
  const b64 = (name) => fs.readFileSync(path.join(SCREENSHOT_DIR, name)).toString('base64');

  const bannerPage = await browser.newPage({ viewport: { width: 1280, height: 640 } });
  await bannerPage.setContent(`
    <html>
      <body style="margin:0;padding:0;background:linear-gradient(135deg,#0f172a 0%,#1e293b 55%,#0f172a 100%);font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;color:#f8fafc;width:1280px;height:640px;overflow:hidden;display:flex;align-items:center;justify-content:space-between;padding:48px 56px;box-sizing:border-box;">
        <div style="width:430px;display:flex;flex-direction:column;gap:16px;">
          <div style="display:inline-flex;align-items:center;gap:10px;">
            <div style="width:38px;height:38px;border-radius:10px;background:#2563eb;display:flex;align-items:center;justify-content:center;font-weight:900;font-size:20px;color:#fff;">S</div>
            <span style="font-size:13px;font-weight:700;letter-spacing:0.14em;color:#60a5fa;">PLAN • COORDINATE • DELIVER</span>
          </div>
          <h1 style="margin:0;font-size:48px;font-weight:900;letter-spacing:-0.03em;line-height:1.08;">SYNCORA</h1>
          <p style="margin:0;font-size:17px;line-height:1.5;color:#cbd5e1;">
            Multi-tenant project scheduling & resource management engineered with deterministic Critical Path Method, conflict detection, and Spring Boot + React + FastAPI.
          </p>
          <div style="display:flex;flex-wrap:wrap;gap:8px;margin-top:8px;">
            ${['Java 21', 'Spring Boot 3.5', 'React 18', 'PostgreSQL 16', 'FastAPI ML', 'Docker'].map((t) => `<span style="padding:6px 12px;border-radius:999px;background:rgba(59,130,246,0.16);border:1px solid rgba(96,165,250,0.35);font-size:12px;font-weight:600;color:#93c5fd;">${t}</span>`).join('')}
          </div>
        </div>
        <div style="position:relative;width:720px;height:520px;">
          <img src="data:image/png;base64,${b64('02-executive-dashboard.png')}" style="position:absolute;top:0;left:0;width:620px;border-radius:14px;border:1px solid rgba(148,163,184,0.3);box-shadow:0 24px 60px rgba(0,0,0,0.55);" />
          <img src="data:image/png;base64,${b64('07-gantt-chart.png')}" style="position:absolute;bottom:0;right:0;width:470px;border-radius:12px;border:1px solid rgba(96,165,250,0.45);box-shadow:0 24px 55px rgba(0,0,0,0.65);" />
        </div>
      </body>
    </html>
  `);
  await bannerPage.screenshot({ path: path.join(ASSET_DIR, 'syncora-banner.png') });
  console.log('Created docs/assets/syncora-banner.png');

  const previewPage = await browser.newPage({ viewport: { width: 1440, height: 840 } });
  await previewPage.setContent(`
    <html>
      <body style="margin:0;padding:32px;background:#0f172a;font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;width:1440px;height:840px;box-sizing:border-box;display:grid;grid-template-columns:1.3fr 1fr;gap:24px;overflow:hidden;">
        <div style="display:flex;flex-direction:column;gap:20px;">
          <img src="data:image/png;base64,${b64('02-executive-dashboard.png')}" style="width:100%;border-radius:12px;border:1px solid rgba(148,163,184,0.28);box-shadow:0 16px 40px rgba(0,0,0,0.45);" />
          <img src="data:image/png;base64,${b64('17-portfolio-analytics.png')}" style="width:100%;border-radius:12px;border:1px solid rgba(148,163,184,0.28);box-shadow:0 16px 40px rgba(0,0,0,0.45);" />
        </div>
        <div style="display:flex;flex-direction:column;gap:20px;">
          <img src="data:image/png;base64,${b64('07-gantt-chart.png')}" style="width:100%;border-radius:12px;border:1px solid rgba(148,163,184,0.28);box-shadow:0 16px 40px rgba(0,0,0,0.45);" />
          <div style="display:flex;gap:16px;align-items:flex-start;">
            <img src="data:image/png;base64,${b64('11-schedule-optimization.png')}" style="width:62%;border-radius:12px;border:1px solid rgba(148,163,184,0.28);box-shadow:0 16px 40px rgba(0,0,0,0.45);" />
            <img src="data:image/png;base64,${b64('24-mobile-dashboard.png')}" style="width:35%;border-radius:16px;border:2px solid rgba(96,165,250,0.45);box-shadow:0 16px 40px rgba(0,0,0,0.55);" />
          </div>
        </div>
      </body>
    </html>
  `);
  await previewPage.screenshot({ path: path.join(ASSET_DIR, 'syncora-preview.png') });
  console.log('Created docs/assets/syncora-preview.png');

  await browser.close();

  if (errors.length > 0) {
    console.error('Page errors encountered during screenshot run:', errors);
    process.exit(1);
  }
  console.log('All screenshots & product assets captured cleanly with 0 pageerrors.');
}

run().catch((err) => {
  console.error(err);
  process.exit(1);
});
