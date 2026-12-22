import { describe, it, expect, beforeEach } from 'vitest';
import { api } from '../services/api';
import { handleMockRequest } from '../services/mockApi';

describe('Project, Task, Scheduling & Conflict Workflows', () => {
  beforeEach(async () => {
    api.defaults.adapter = async (config) => handleMockRequest(config);
    const authRes = await api.post('/auth/login', { username: 'admin', password: 'admin' });
    localStorage.setItem('prs_user', JSON.stringify(authRes.data));
    localStorage.setItem('prs_current_org_id', String(authRes.data.organizationId || 1));
  });

  it('creates, updates, and retrieves a project and associated task lifecycle', async () => {
    const createdProj = await api.post('/projects', {
      name: 'Vitest Delivery Pipeline',
      description: 'End-to-end frontend workflow test',
      startDate: '2026-12-01',
      deadline: '2026-12-30',
      priority: 'HIGH',
      status: 'PLANNED',
      progress: 0,
    });
    expect([200, 201]).toContain(createdProj.status);
    const projectId = createdProj.data.id;

    const createdTask = await api.post('/tasks', {
      projectId,
      name: 'Automated Regression Gate',
      estimatedDuration: 4,
      priority: 'CRITICAL',
      status: 'TODO',
      progress: 0,
    });
    expect([200, 201]).toContain(createdTask.status);
    expect(createdTask.data.projectId).toBe(projectId);

    const updatedProj = await api.put(`/projects/${projectId}`, {
      name: 'Vitest Delivery Pipeline v2',
      status: 'IN_PROGRESS',
      progress: 35,
    });
    expect(updatedProj.data.name).toBe('Vitest Delivery Pipeline v2');
  });

  it('fetches project schedule, CPM path, conflicts, and optimization runs cleanly', async () => {
    const projects = await api.get('/projects');
    const firstId = projects.data[0].id;

    const scheduleRes = await api.get(`/projects/${firstId}/schedule`);
    expect(scheduleRes.status).toBe(200);
    expect(Array.isArray(scheduleRes.data.tasks)).toBe(true);
    expect(Array.isArray(scheduleRes.data.conflicts)).toBe(true);

    const optRes = await api.post(`/projects/${firstId}/optimization/runs`, {
      selectedObjective: 'BALANCED',
    });
    expect([200, 201]).toContain(optRes.status);
    expect(optRes.data.status).toBe('COMPLETED');
  });
});
