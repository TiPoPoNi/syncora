import { describe, it, expect } from 'vitest';
import { api, isDemoModeActive, notifyBackendStatus, resetClientDemoData } from '../services/api';
import { handleMockRequest } from '../services/mockApi';

describe('Environment Separation & Client CPM Verification', () => {
  it('defaults to non-demo API mode when not hosted on github.io and VITE_DEMO_MODE is unset', () => {
    expect(isDemoModeActive).toBe(false);
    expect(typeof notifyBackendStatus).toBe('function');
  });

  it('computes deterministic client-side critical path & resets Nexora demo dataset cleanly', async () => {
    await resetClientDemoData();

    const projectsRes = await handleMockRequest({ url: '/projects', method: 'get' });
    expect(projectsRes.status).toBe(200);
    expect(projectsRes.data.length).toBe(5);
    expect(projectsRes.data[0].name).toBe('E-Commerce Platform');

    const cpmRes = await handleMockRequest({ url: '/projects/1/critical-path', method: 'get' });
    expect(cpmRes.status).toBe(200);
    expect(cpmRes.data.criticalTaskIds.length).toBeGreaterThan(0);
    expect(cpmRes.data.minimumDurationWorkingDays).toBeGreaterThan(0);

    const dashboardRes = await handleMockRequest({ url: '/dashboard', method: 'get' });
    expect(dashboardRes.status).toBe(200);
    expect(dashboardRes.data.totalProjects).toBe(5);
    expect(dashboardRes.data.resourceConflictsCount).toBe(1);
    expect(api.defaults.timeout).toBeGreaterThan(0);
  });
});
