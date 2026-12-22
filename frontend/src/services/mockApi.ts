import {
  INITIAL_ORGS,
  INITIAL_CLIENTS,
  INITIAL_WORKERS,
  INITIAL_VENDORS,
  INITIAL_PROJECTS,
  INITIAL_TASKS,
  INITIAL_USERS,
  INITIAL_MEMBERS,
  INITIAL_PROFILE_CHANGE_REQUESTS,
  INITIAL_USER_PROFILE,
  INITIAL_USER_PREFERENCES,
  INITIAL_NOTIFICATIONS,
  INITIAL_NOTIFICATION_PREFERENCES,
  INITIAL_TASK_DELAYS,
  INITIAL_OPTIMIZATION_RUNS,
  INITIAL_ALTERNATIVES,
  INITIAL_RECOMMENDATIONS,
  INITIAL_AUDIT_LOGS,
  INITIAL_DELIVERABLES,
  INITIAL_DELIVERABLE_DOCUMENTS,
  INITIAL_DELIVERABLE_APPROVALS,
  INITIAL_APPROVAL_GATES,
  INITIAL_BUDGETS,
  INITIAL_BUDGET_REVISIONS,
  INITIAL_QUOTATIONS,
  INITIAL_PURCHASE_ORDERS,
  INITIAL_PO_DELIVERIES,
  INITIAL_EXPENSES,
  INITIAL_CALENDARS,
  INITIAL_WEBHOOKS,
  INITIAL_WEBHOOK_DELIVERIES,
  INITIAL_API_KEYS,
  MockProject,
  MockTask,
  MockWorker,
  MockClient,
  MockVendor,
} from './mockData';

// Versioned prefix prevents stale v1 demo state in localStorage from breaking typed views
const STORAGE_PREFIX = 'syncora_demo_v2_';

function getStorage<T>(key: string, defaultVal: T): T {
  try {
    const raw = localStorage.getItem(STORAGE_PREFIX + key);
    if (!raw) {
      localStorage.setItem(STORAGE_PREFIX + key, JSON.stringify(defaultVal));
      return JSON.parse(JSON.stringify(defaultVal));
    }
    return JSON.parse(raw);
  } catch {
    return JSON.parse(JSON.stringify(defaultVal));
  }
}

function setStorage<T>(key: string, val: T): void {
  try {
    localStorage.setItem(STORAGE_PREFIX + key, JSON.stringify(val));
  } catch {
    // Ignore storage quota errors in restricted mobile private mode
  }
}

function parseBody(config: any): any {
  const raw = config?.data;
  if (!raw) return {};
  if (typeof FormData !== 'undefined' && raw instanceof FormData) {
    return raw;
  }
  if (typeof raw === 'string') {
    try {
      return JSON.parse(raw || '{}');
    } catch {
      return {};
    }
  }
  return raw;
}

function getQuery(config: any, fullUrl: string): URLSearchParams {
  const qs = fullUrl.includes('?') ? fullUrl.split('?')[1] : '';
  const params = new URLSearchParams(qs);
  if (config?.params && typeof config.params === 'object') {
    for (const [k, v] of Object.entries(config.params)) {
      if (v !== undefined && v !== null && String(v) !== '') {
        params.set(k, String(v));
      }
    }
  }
  return params;
}

function addDays(dateStr: string, days: number): string {
  const base = new Date(dateStr || '2026-11-24');
  if (Number.isNaN(base.getTime())) return '2026-12-30';
  base.setDate(base.getDate() + days);
  return base.toISOString().split('T')[0];
}

function buildDependencyEdges(tasks: MockTask[]) {
  const stored = getStorage<any[] | null>('dep_edges', null);
  if (stored) return stored;
  const edges: any[] = [];
  let nextId = 1;
  for (const t of tasks) {
    for (const predId of t.predecessorTaskIds || []) {
      edges.push({
        id: nextId++,
        projectId: t.projectId,
        taskId: t.id,
        predecessorTaskId: predId,
        dependencyType: 'FINISH_TO_START',
      });
    }
  }
  setStorage('dep_edges', edges);
  return edges;
}

function enrichTasksWithEdges(tasks: MockTask[]) {
  const edges = buildDependencyEdges(tasks);
  return tasks.map((t) => {
    const preds = edges.filter((e) => e.taskId === t.id);
    const succs = edges.filter((e) => e.predecessorTaskId === t.id);
    const blockingPreds = preds.filter((e) => {
      const pTask = tasks.find((x) => x.id === e.predecessorTaskId);
      return pTask && pTask.status !== 'COMPLETED';
    });
    return {
      ...t,
      predecessorCount: preds.length,
      successorCount: succs.length,
      isBlocked: t.status === 'BLOCKED' || blockingPreds.length > 0,
      blockedReason:
        t.blockedReason ||
        (blockingPreds.length > 0
          ? `Waiting on ${blockingPreds
              .map((e) => tasks.find((x) => x.id === e.predecessorTaskId)?.name || `Task #${e.predecessorTaskId}`)
              .join(', ')}`
          : undefined),
    };
  });
}

function computeCpmForProject(projectId: number) {
  const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS);
  const project = projects.find((p) => p.id === projectId) || projects[0];
  const allTasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
  const edges = buildDependencyEdges(allTasks);
  const projTasks = allTasks.filter((t) => t.projectId === project.id);
  const startBase = project.startDate || '2026-11-01';

  // Client-side Kahn topological sort & Forward/Backward CPM pass for authentic demo calculations
  const inDegree = new Map<number, number>();
  const predsMap = new Map<number, number[]>();
  const succsMap = new Map<number, number[]>();
  projTasks.forEach((t) => {
    inDegree.set(t.id, 0);
    predsMap.set(t.id, []);
    succsMap.set(t.id, []);
  });

  edges.forEach((e) => {
    if (predsMap.has(e.taskId) && succsMap.has(e.predecessorTaskId)) {
      predsMap.get(e.taskId)!.push(e.predecessorTaskId);
      succsMap.get(e.predecessorTaskId)!.push(e.taskId);
      inDegree.set(e.taskId, (inDegree.get(e.taskId) || 0) + 1);
    }
  });

  const queue: MockTask[] = projTasks.filter((t) => (inDegree.get(t.id) || 0) === 0);
  const topo: MockTask[] = [];
  const tempIn = new Map(inDegree);
  while (queue.length > 0) {
    const cur = queue.shift()!;
    topo.push(cur);
    for (const sId of succsMap.get(cur.id) || []) {
      const next = (tempIn.get(sId) || 1) - 1;
      tempIn.set(sId, next);
      if (next === 0) {
        const sTask = projTasks.find((t) => t.id === sId);
        if (sTask) queue.push(sTask);
      }
    }
  }
  const ordered = topo.length === projTasks.length ? topo : projTasks;

  const esMap = new Map<number, number>();
  const efMap = new Map<number, number>();
  const durMap = new Map<number, number>();

  for (const t of ordered) {
    const dur = Math.max(0, t.estimatedDuration ?? 5);
    durMap.set(t.id, dur);
    let es = 0;
    for (const pId of predsMap.get(t.id) || []) {
      es = Math.max(es, efMap.get(pId) || 0);
    }
    esMap.set(t.id, es);
    efMap.set(t.id, es + dur);
  }

  const projectDur = Array.from(efMap.values()).reduce((m, v) => Math.max(m, v), 0);
  const lsMap = new Map<number, number>();
  const lfMap = new Map<number, number>();

  for (let i = ordered.length - 1; i >= 0; i--) {
    const t = ordered[i];
    const dur = durMap.get(t.id) || 0;
    const succs = succsMap.get(t.id) || [];
    const lf = succs.length === 0
      ? projectDur
      : succs.reduce((m, sId) => Math.min(m, lsMap.get(sId) ?? projectDur), projectDur);
    lfMap.set(t.id, lf);
    lsMap.set(t.id, lf - dur);
  }

  const cpmTasks = ordered.map((t) => {
    const preds = predsMap.get(t.id) || [];
    const succs = succsMap.get(t.id) || [];
    const dur = durMap.get(t.id) || 0;
    const es = esMap.get(t.id) || 0;
    const ef = efMap.get(t.id) || 0;
    const ls = lsMap.get(t.id) || 0;
    const lf = lfMap.get(t.id) || 0;
    const slack = Math.max(0, ls - es);
    const esDate = t.plannedStartDate || addDays(startBase, es);
    const efDate = t.plannedFinishDate || addDays(esDate, Math.max(0, dur - 1));

    return {
      taskId: t.id,
      taskName: t.name,
      duration: dur,
      earlyStart: es,
      earlyFinish: ef,
      lateStart: ls,
      lateFinish: lf,
      totalSlack: slack,
      critical: slack === 0,
      earlyStartDate: esDate,
      earlyFinishDate: efDate,
      lateStartDate: addDays(esDate, slack),
      lateFinishDate: addDays(efDate, slack),
      predecessorTaskIds: preds,
      successorTaskIds: succs,
    };
  });

  const criticalItems = cpmTasks.filter((c) => c.critical);
  const criticalTaskIds = criticalItems.map((c) => c.taskId);
  const earliestProjected = cpmTasks.reduce(
    (maxD, c) => (c.earlyFinishDate > maxD ? c.earlyFinishDate : maxD),
    startBase
  );

  return {
    projectId: project.id,
    projectName: project.name,
    projectStartDate: startBase,
    earliestProjectedCompletion: earliestProjected,
    minimumDurationWorkingDays: projectDur || 1,
    tasks: cpmTasks,
    criticalTaskIds,
    representativeCriticalPath: criticalTaskIds,
    allCriticalPaths: criticalTaskIds.length ? [criticalTaskIds] : [],
    criticalTaskNames: criticalItems.map((c) => c.taskName),
  };
}

function buildDelayImpactForProject(projectId: number) {
  const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS);
  const project = projects.find((p) => p.id === projectId) || projects[0];
  const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS).filter((t) => t.projectId === project.id);
  const delays = getStorage<any[]>('task_delays', INITIAL_TASK_DELAYS);
  const projDelays = delays.filter((d) => tasks.some((t) => t.id === d.taskId) || (project.id === 1 && d.taskId === 3));

  const baselineMap = getStorage<Record<number, string>>('baselines', {});
  const baselineCompletionDate = baselineMap[project.id] || project.expectedCompletionDate || '2026-12-30';
  const totalSlipDays = projDelays.reduce((sum, d) => sum + Number(d.delayDurationDays || 0), 0);
  const forecastCompletionDate =
    totalSlipDays > 0 ? addDays(baselineCompletionDate, Math.min(totalSlipDays, 6)) : baselineCompletionDate;

  const affectedSet = new Set<string>();
  const reasonsSet = new Set<string>();
  for (const d of projDelays) {
    affectedSet.add(d.taskName);
    reasonsSet.add(String(d.delayReason || 'DEPENDENCY_SLIP').replace(/_/g, ' '));
  }
  const criticalTasksAffected = tasks
    .filter((t) => t.priority === 'CRITICAL' || affectedSet.has(t.name))
    .slice(0, 2)
    .map((t) => t.name);
  const unaffectedTasks = tasks.filter((t) => !affectedSet.has(t.name)).map((t) => t.name);
  const origCp = tasks.slice(0, Math.min(4, tasks.length)).map((t) => t.name);

  const deadlineDate = project.deadline || '2027-02-28';
  const varianceFromDeadline =
    forecastCompletionDate > deadlineDate
      ? Math.max(1, totalSlipDays)
      : -Math.max(5, 18 - totalSlipDays);

  return {
    projectId: project.id,
    projectName: project.name,
    projectStartDate: project.startDate,
    baselineCompletionDate,
    forecastCompletionDate,
    clientDeadline: deadlineDate,
    varianceFromBaselineWorkingDays: totalSlipDays,
    varianceFromDeadlineWorkingDays: varianceFromDeadline,
    deadlineStatus: varianceFromDeadline > 0 ? 'FORECAST_MISS' : totalSlipDays > 0 ? 'AT_RISK' : 'ON_TRACK',
    reportedDelays: projDelays,
    affectedTasks: Array.from(affectedSet),
    unaffectedTasks,
    criticalTasksAffected: projDelays.length > 0 ? criticalTasksAffected : [],
    primaryDelayReasons: reasonsSet.size > 0 ? Array.from(reasonsSet) : ['No active delays reported'],
    explanation:
      projDelays.length > 0
        ? `${projDelays.length} recorded delay event(s) shifted forecast completion by ${totalSlipDays} working day(s) relative to saved CPM baseline.`
        : 'All tasks are tracking within deterministic CPM float buffers relative to the saved baseline.',
    criticalPathChanged: totalSlipDays >= 3,
    originalCriticalPath: origCp,
    revisedCriticalPath: origCp,
  };
}

export async function handleMockRequest(config: any): Promise<any> {
  const method = (config.method || 'get').toLowerCase();
  const fullUrl = config.url || '';
  const urlPath = fullUrl.replace(/^(?:https?:\/\/[^/]+)?(?:\/api)?/, '').split('?')[0];
  const query = getQuery(config, fullUrl);

  const ok = (data: any, status = 200) => ({
    data,
    status,
    statusText: 'OK',
    headers: { 'content-type': 'application/json' },
    config,
  });

  const okBlob = (content: string, mime = 'text/plain', status = 200) => ({
    data: new Blob([content], { type: mime }),
    status,
    statusText: 'OK',
    headers: { 'content-type': mime },
    config,
  });

  const fail = (message: string, status = 400) =>
    Promise.reject({
      message,
      response: { status, data: { message } },
    });

  // 1. Health check
  if (urlPath === '/health') {
    return ok({ status: 'UP', mode: 'STANDALONE_DEMO', message: 'Syncora Live Interactive Demo Mode' });
  }

  // 2. Authentication, Activation & Password Reset
  if (urlPath === '/auth/login' && method === 'post') {
    const body = parseBody(config);
    const rawIdent = String(body.username || body.identifier || 'admin').trim().toLowerCase();
    const requestedOrg = (body.organizationCode || (rawIdent.startsWith('stk-') ? 'STK' : 'NEX')).toUpperCase();
    const orgCode = requestedOrg === 'STK' ? 'STK' : 'NEX';

    let username = rawIdent;
    let role = 'ADMIN';
    let userRole = 'ORGANIZATION_OWNER';
    let empId = orgCode === 'STK' ? 'STK-EMP-0001' : `${orgCode}-EMP-0001`;

    if (rawIdent.includes('manager') || rawIdent.includes('emp-0002')) {
      username = 'manager';
      role = 'PROJECT_MANAGER';
      userRole = 'PROJECT_MANAGER';
      empId = `${orgCode}-EMP-0002`;
    } else if (rawIdent.includes('worker') || rawIdent.includes('emp-0003')) {
      username = 'worker';
      role = 'WORKER';
      userRole = 'WORKER';
      empId = `${orgCode}-EMP-0003`;
    } else if (rawIdent.includes('client') || rawIdent.includes('emp-0004')) {
      username = 'client';
      role = 'CLIENT';
      userRole = 'CLIENT';
      empId = `${orgCode}-EMP-0004`;
    } else if (rawIdent.includes('vendor') || rawIdent.includes('emp-0005')) {
      username = 'vendor';
      role = 'VENDOR';
      userRole = 'VENDOR';
      empId = `${orgCode}-EMP-0005`;
    } else if (rawIdent.includes('admin') || rawIdent.includes('emp-0001')) {
      username = 'admin';
      role = 'ADMIN';
      userRole = 'ORGANIZATION_OWNER';
    }

    const orgName = orgCode === 'STK' ? 'Stark Industries' : 'Nexora Technologies';
    const orgSlug = orgCode === 'STK' ? 'stark-industries' : 'nexora-technologies';
    const orgId = orgCode === 'STK' ? 2 : 1;

    return ok({
      id: 1,
      username,
      role,
      userRole,
      token: 'demo_live_jwt_token_syncora_2026',
      email: `${username}@${orgSlug}.example`,
      organizationId: orgId,
      organizationName: orgName,
      organizationSlug: orgSlug,
      organizationCode: orgCode,
      employeeId: empId,
      memberships: [
        {
          organizationId: 1,
          organizationName: 'Nexora Technologies',
          organizationSlug: 'nexora-technologies',
          organizationCode: 'NEX',
          role: 'ORGANIZATION_OWNER',
          status: 'ACTIVE',
          employeeId: 'NEX-EMP-0001',
        },
        {
          organizationId: 2,
          organizationName: 'Stark Industries',
          organizationSlug: 'stark-industries',
          organizationCode: 'STK',
          role: 'ORGANIZATION_ADMIN',
          status: 'ACTIVE',
          employeeId: 'STK-EMP-0001',
        },
      ],
    });
  }

  if (urlPath === '/auth/register-organization' && method === 'post') {
    const body = parseBody(config);
    const orgs = getStorage('orgs', INITIAL_ORGS);
    const orgCode = (body.organizationCode || 'NEW').toUpperCase();
    const newOrg = {
      id: orgs.length + 1,
      name: body.organizationName || 'New Workspace',
      slug: (body.organizationSlug || 'new-workspace').toLowerCase(),
      orgCode,
      status: 'ACTIVE' as const,
      userRole: 'ORGANIZATION_OWNER',
      currentUserRole: 'ORGANIZATION_OWNER',
      createdAt: new Date().toISOString(),
    };
    orgs.push(newOrg);
    setStorage('orgs', orgs);

    return ok({
      id: 10,
      username: body.ownerUsername || 'owner',
      role: 'ADMIN',
      userRole: 'ORGANIZATION_OWNER',
      token: 'demo_registered_token_2026',
      email: body.ownerEmail || 'owner@new.com',
      organizationId: newOrg.id,
      organizationName: newOrg.name,
      organizationSlug: newOrg.slug,
      organizationCode: newOrg.orgCode,
      employeeId: `${newOrg.orgCode}-EMP-0001`,
      memberships: [
        {
          organizationId: newOrg.id,
          organizationName: newOrg.name,
          organizationSlug: newOrg.slug,
          organizationCode: newOrg.orgCode,
          role: 'ORGANIZATION_OWNER',
          status: 'ACTIVE',
          employeeId: `${newOrg.orgCode}-EMP-0001`,
        },
      ],
    });
  }

  if (urlPath === '/auth/activate/verify') {
    const token = (query.get('token') || '').trim();
    if (!token || token.toLowerCase() === 'invalid' || token.toLowerCase() === 'expired') {
      return fail('Invalid or expired invitation token.', 400);
    }
    return ok({
      email: 'priya.nair@nexora.example',
      organizationName: 'Nexora Technologies',
      role: 'PROJECT_MANAGER',
      employeeId: 'NEX-EMP-0006',
      valid: true,
    });
  }

  if (urlPath === '/auth/activate' && method === 'post') {
    const body = parseBody(config);
    return ok({
      message: 'Account activated successfully.',
      username: body.username || 'priya.nair',
      organizationName: 'Nexora Technologies',
    });
  }

  if (urlPath === '/auth/password-reset/request' && method === 'post') {
    return ok({
      message: 'If that account exists, password reset instructions have been queued.',
    });
  }

  if (urlPath === '/auth/password-reset/verify') {
    const token = (query.get('token') || '').trim();
    if (!token || token.toLowerCase() === 'invalid' || token.toLowerCase() === 'expired') {
      return fail('Invalid or expired password reset token.', 400);
    }
    return ok({
      username: 'manager',
      email: 'alex.mercer@nexora.example',
      valid: true,
    });
  }

  if (urlPath === '/auth/password-reset/confirm' && method === 'post') {
    return ok({ message: 'Your password has been updated. You can now sign in.' });
  }

  if (urlPath === '/auth/change-password' && method === 'post') {
    return ok({ message: 'Password updated successfully.' });
  }

  // 3. Users, Profile & Preferences
  if (urlPath === '/users') {
    return ok(getStorage('users', INITIAL_USERS));
  }

  if (urlPath === '/users/me/preferences') {
    const prefs = getStorage('user_prefs', INITIAL_USER_PREFERENCES);
    if (method === 'put') {
      const updated = { ...prefs, ...parseBody(config) };
      setStorage('user_prefs', updated);
      return ok(updated);
    }
    return ok(prefs);
  }

  if (urlPath === '/users/me/preferences/reset' && method === 'post') {
    setStorage('user_prefs', INITIAL_USER_PREFERENCES);
    return ok(INITIAL_USER_PREFERENCES);
  }

  if (urlPath === '/users/me/notification-preferences') {
    const notifPrefs = getStorage('notif_prefs', INITIAL_NOTIFICATION_PREFERENCES);
    if (method === 'put') {
      const updated = { ...notifPrefs, ...parseBody(config) };
      setStorage('notif_prefs', updated);
      return ok(updated);
    }
    return ok(notifPrefs);
  }

  if (urlPath === '/users/me/profile') {
    const profile = getStorage('user_profile', INITIAL_USER_PROFILE);
    const requests = getStorage('profile_change_requests', INITIAL_PROFILE_CHANGE_REQUESTS);
    const myPending = requests.find((r) => r.userId === profile.userId && r.status === 'PENDING');
    return ok({
      ...profile,
      hasPendingChangeRequest: Boolean(myPending),
      pendingChangeRequestId: myPending ? myPending.id : null,
    });
  }

  if (urlPath === '/users/me/profile/change-requests') {
    const requests = getStorage<any[]>('profile_change_requests', INITIAL_PROFILE_CHANGE_REQUESTS);
    const profile = getStorage('user_profile', INITIAL_USER_PROFILE);
    if (method === 'get') {
      return ok(requests.filter((r) => r.userId === profile.userId));
    }
    if (method === 'post') {
      const body = parseBody(config);
      const emailChanged = Boolean(body.proposedWorkEmail && body.proposedWorkEmail !== profile.email);
      const created = {
        id: Date.now(),
        userId: profile.userId,
        username: profile.username,
        employeeName: profile.fullName || profile.username,
        employeeId: profile.employeeId || 'NEX-EMP-0001',
        organizationId: profile.organizationId || 1,
        organizationName: profile.organizationName || 'Nexora Technologies',
        proposedFullName: body.proposedFullName ?? profile.fullName,
        proposedPhone: body.proposedPhone ?? profile.phone,
        proposedJobTitle: body.proposedJobTitle ?? profile.jobTitle,
        proposedDepartment: body.proposedDepartment ?? profile.department,
        proposedWorkEmail: body.proposedWorkEmail ?? profile.email,
        proposedAvatarUrl: body.proposedAvatarUrl ?? profile.avatarUrl,
        existingFullName: profile.fullName,
        existingPhone: profile.phone,
        existingJobTitle: profile.jobTitle,
        existingDepartment: profile.department,
        existingWorkEmail: profile.email,
        existingAvatarUrl: profile.avatarUrl,
        status: 'PENDING',
        emailVerified: !emailChanged,
        submissionComment: body.submissionComment || null,
        reviewComment: null,
        reviewedByUserId: null,
        reviewedByUsername: null,
        createdAt: new Date().toISOString(),
        reviewedAt: null,
      };
      requests.unshift(created);
      setStorage('profile_change_requests', requests);
      return ok(created, 201);
    }
  }

  const verifyEmailMatch = urlPath.match(/^\/profile-change-requests\/(\d+)\/verify-email$/);
  if (verifyEmailMatch && method === 'post') {
    const reqId = Number(verifyEmailMatch[1]);
    const requests = getStorage<any[]>('profile_change_requests', INITIAL_PROFILE_CHANGE_REQUESTS);
    const idx = requests.findIndex((r) => r.id === reqId);
    if (idx !== -1) {
      requests[idx].emailVerified = true;
      setStorage('profile_change_requests', requests);
      return ok(requests[idx]);
    }
    return ok({ id: reqId, emailVerified: true });
  }

  const pcrDecisionMatch = urlPath.match(/^\/profile-change-requests\/(\d+)\/(approve|reject)$/);
  if (pcrDecisionMatch && method === 'post') {
    const reqId = Number(pcrDecisionMatch[1]);
    const action = pcrDecisionMatch[2];
    const body = parseBody(config);
    const requests = getStorage<any[]>('profile_change_requests', INITIAL_PROFILE_CHANGE_REQUESTS);
    const idx = requests.findIndex((r) => r.id === reqId);
    if (idx !== -1) {
      requests[idx] = {
        ...requests[idx],
        status: action === 'approve' ? 'APPROVED' : 'REJECTED',
        reviewComment: body.reviewComment || body.comment || (action === 'approve' ? 'Approved in demo workspace' : 'Rejected'),
        reviewedByUserId: 1,
        reviewedByUsername: 'admin',
        reviewedAt: new Date().toISOString(),
      };
      setStorage('profile_change_requests', requests);

      if (action === 'approve' && requests[idx].userId === INITIAL_USER_PROFILE.userId) {
        const profile = getStorage('user_profile', INITIAL_USER_PROFILE);
        setStorage('user_profile', {
          ...profile,
          fullName: requests[idx].proposedFullName ?? profile.fullName,
          phone: requests[idx].proposedPhone ?? profile.phone,
          jobTitle: requests[idx].proposedJobTitle ?? profile.jobTitle,
          department: requests[idx].proposedDepartment ?? profile.department,
          email: requests[idx].proposedWorkEmail ?? profile.email,
        });
      }
      return ok(requests[idx]);
    }
    return ok({ message: `Request ${action}d` });
  }

  // 4. Organizations & Members
  if (urlPath === '/organizations') {
    const orgs = getStorage<any[]>('orgs', INITIAL_ORGS);
    if (method === 'get') return ok(orgs);
    if (method === 'post') {
      const body = parseBody(config);
      const created = {
        id: Date.now(),
        name: body.name || 'New Workspace',
        slug: (body.slug || body.name || 'new-workspace').toLowerCase().replace(/\s+/g, '-'),
        orgCode: (body.orgCode || (body.name || 'NEW').slice(0, 3)).toUpperCase(),
        status: 'ACTIVE',
        userRole: 'ORGANIZATION_OWNER',
        currentUserRole: 'ORGANIZATION_OWNER',
        createdAt: new Date().toISOString(),
      };
      orgs.push(created);
      setStorage('orgs', orgs);
      return ok(created, 201);
    }
  }

  const orgUpdateMatch = urlPath.match(/^\/organizations\/(\d+)$/);
  if (orgUpdateMatch && method === 'put') {
    const orgId = Number(orgUpdateMatch[1]);
    const body = parseBody(config);
    const orgs = getStorage<any[]>('orgs', INITIAL_ORGS);
    const idx = orgs.findIndex((o) => o.id === orgId);
    if (idx !== -1) {
      orgs[idx] = { ...orgs[idx], ...body, updatedAt: new Date().toISOString() };
      setStorage('orgs', orgs);
      return ok(orgs[idx]);
    }
    return ok(body);
  }

  const orgMembersMatch = urlPath.match(/^\/organizations\/(\d+)\/members$/);
  if (orgMembersMatch && method === 'get') {
    let members = getStorage<any[]>('members', INITIAL_MEMBERS);
    const statusFilter = query.get('status');
    const roleFilter = query.get('role');
    const searchFilter = (query.get('search') || '').toLowerCase();
    if (statusFilter && statusFilter !== 'ALL') {
      members = members.filter((m) => m.status === statusFilter);
    }
    if (roleFilter && roleFilter !== 'ALL') {
      members = members.filter((m) => m.role === roleFilter);
    }
    if (searchFilter) {
      members = members.filter(
        (m) =>
          (m.username || '').toLowerCase().includes(searchFilter) ||
          (m.fullName || '').toLowerCase().includes(searchFilter) ||
          (m.email || '').toLowerCase().includes(searchFilter) ||
          (m.employeeId || '').toLowerCase().includes(searchFilter)
      );
    }
    return ok(members);
  }

  const orgInviteMatch = urlPath.match(/^\/organizations\/(\d+)\/members\/invite$/);
  if (orgInviteMatch && method === 'post') {
    const body = parseBody(config);
    const members = getStorage<any[]>('members', INITIAL_MEMBERS);
    const token = `demo-invite-${Date.now()}`;
    const invited = {
      id: Date.now(),
      membershipId: Date.now(),
      userId: Date.now(),
      username: body.username || (body.email || 'member').split('@')[0],
      fullName: body.fullName || '',
      email: body.email || 'new.member@nexora.example',
      role: body.role || 'WORKER',
      status: 'PENDING',
      employeeId: body.employeeId || `NEX-EMP-000${members.length + 1}`,
      invitationStatus: 'PENDING',
      invitationExpiresAt: addDays(new Date().toISOString().split('T')[0], 7) + 'T23:59:59Z',
      activationLink: `/activate?token=${token}`,
      joinedAt: new Date().toISOString(),
    };
    members.push(invited);
    setStorage('members', members);
    return ok(invited, 201);
  }

  const memberActionMatch = urlPath.match(/^\/organizations\/(\d+)\/members\/(\d+)\/(resend-invite|revoke-invite)$/);
  if (memberActionMatch && method === 'post') {
    const memberId = Number(memberActionMatch[2]);
    const action = memberActionMatch[3];
    const members = getStorage<any[]>('members', INITIAL_MEMBERS);
    const idx = members.findIndex((m) => m.id === memberId);
    if (idx !== -1) {
      if (action === 'resend-invite') {
        members[idx].invitationStatus = 'PENDING';
        members[idx].activationLink = `/activate?token=demo-invite-resent-${Date.now()}`;
        members[idx].invitationExpiresAt = addDays(new Date().toISOString().split('T')[0], 7) + 'T23:59:59Z';
      } else {
        members[idx].status = 'SUSPENDED';
        members[idx].invitationStatus = 'REVOKED';
      }
      setStorage('members', members);
      return ok(members[idx]);
    }
    return ok({ message: 'Invitation updated' });
  }

  const memberCrudMatch = urlPath.match(/^\/organizations\/(\d+)\/members\/(\d+)$/);
  if (memberCrudMatch) {
    const memberId = Number(memberCrudMatch[2]);
    const members = getStorage<any[]>('members', INITIAL_MEMBERS);
    if (method === 'put') {
      const body = parseBody(config);
      const idx = members.findIndex((m) => m.id === memberId);
      if (idx !== -1) {
        members[idx] = { ...members[idx], ...body };
        setStorage('members', members);
        return ok(members[idx]);
      }
      return ok(body);
    }
    if (method === 'delete') {
      setStorage('members', members.filter((m) => m.id !== memberId));
      return ok({ message: 'Member removed' });
    }
  }

  const orgPcrMatch = urlPath.match(/^\/organizations\/(\d+)\/profile-change-requests$/);
  if (orgPcrMatch && method === 'get') {
    let requests = getStorage<any[]>('profile_change_requests', INITIAL_PROFILE_CHANGE_REQUESTS);
    const statusFilter = query.get('status');
    if (statusFilter && statusFilter !== 'ALL') {
      requests = requests.filter((r) => r.status === statusFilter);
    }
    return ok(requests);
  }

  // 5. Dashboard
  if (urlPath === '/dashboard') {
    const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
    const workers = getStorage<MockWorker[]>('workers', INITIAL_WORKERS);
    const vendors = getStorage<MockVendor[]>('vendors', INITIAL_VENDORS);

    const activeProjects = projects.filter((p) => p.status === 'IN_PROGRESS').length;
    const completedProjects = projects.filter((p) => p.status === 'COMPLETED').length;

    return ok({
      totalProjects: projects.length,
      activeProjects,
      completedProjects,
      delayedProjects: projects.filter((p) => p.id === 2).length,
      projectsAtRisk: projects.filter((p) => p.id === 1 || p.id === 2).length,
      totalWorkers: workers.length,
      totalVendors: vendors.length,
      upcomingDeadlines: tasks.filter((t) => t.status !== 'COMPLETED').length,
      overdueTasks: tasks.filter((t) => t.status === 'BLOCKED').length,
      resourceConflictsCount: 1,
      recentProjects: projects.slice(0, 4).map((p) => ({
        id: p.id,
        name: p.name,
        clientName: p.clientName,
        status: p.status,
        progress: p.progress,
        deadline: p.deadline,
        expectedCompletionDate: p.expectedCompletionDate,
        isDelayed: p.id === 2,
        hasResourceConflict: p.id === 1,
        atRisk: p.id === 1 || p.id === 2,
        riskReason:
          p.id === 1
            ? 'Resource overlap flagged on Task #3 during CPM leveling window'
            : p.id === 2
              ? 'Hardware HSM delivery delayed 4 working days'
              : undefined,
      })),
      projectsRequiringAttention: [
        {
          id: 1,
          name: 'E-Commerce Platform',
          clientName: 'Kite Retail Group',
          status: 'IN_PROGRESS',
          progress: 72,
          deadline: '2027-02-28',
          expectedCompletionDate: '2026-12-30',
          isDelayed: false,
          hasResourceConflict: true,
          atRisk: true,
          riskReason: 'Temporal resource overlap on Task #3 (Payment Gateway & Conflict Detection API)',
          conflictDetails: ['Arjun Patel allocated across concurrent project tasks during Nov 19-28'],
        },
        {
          id: 2,
          name: 'Enterprise Cloud Migration',
          clientName: 'Meridian FinBank',
          status: 'IN_PROGRESS',
          progress: 62,
          deadline: '2027-01-31',
          expectedCompletionDate: '2027-02-04',
          isDelayed: true,
          hasResourceConflict: false,
          atRisk: true,
          riskReason: 'Vendor HSM delivery slipped 4 working days beyond client deadline',
        },
      ],
      upcomingMilestones: tasks
        .filter((t) => t.status !== 'COMPLETED')
        .slice(0, 4)
        .map((t) => ({
          id: t.id,
          taskName: t.name,
          projectName: t.projectName || 'E-Commerce Platform',
          deadline: t.deadline || t.plannedFinishDate,
          plannedFinishDate: t.plannedFinishDate,
          priority: t.priority,
          status: t.status,
          deadlineExceeded: t.id === 8,
          delayDays: t.id === 8 ? 4 : 0,
        })),
      resourceWorkload: workers.map((w) => ({
        workerId: w.id,
        name: w.name,
        skills: w.skills,
        status: w.status,
        rosterStatus: w.status,
        activeAssignedTasks: tasks.filter((t) => t.assignedWorkerId === w.id && t.status !== 'COMPLETED').length || w.activeAssignedTasks || 0,
        hasConflict: w.id === 2,
        workloadStatus: w.id === 2 ? 'OVERALLOCATED' : 'OPTIMAL',
        workloadSummary: w.id === 2 ? '9.5h / 8.0h capacity (1 conflict)' : '6.0h / 8.0h capacity',
      })),
      recentActivities: [
        {
          id: 1,
          action: 'SCHEDULE_RECALCULATED',
          projectName: 'E-Commerce Platform',
          performedBy: 'Alex Mercer',
          details: 'Deterministic CPM pass verified; 1 resource overlap flagged for optimization.',
          timestamp: '2026-11-24T06:15:00Z',
        },
        {
          id: 2,
          action: 'RECOMMENDATION_PROPOSED',
          projectName: 'E-Commerce Platform',
          performedBy: 'Bounded Optimizer Engine',
          details: 'Generated 2 candidate schedules eliminating Arjun Patel double-booking.',
          timestamp: '2026-11-24T05:40:00Z',
        },
        {
          id: 3,
          action: 'PURCHASE_ORDER_APPROVED',
          projectName: 'Enterprise Cloud Migration',
          performedBy: 'Rishi Anand',
          details: 'PO-2026-101 approved for CloudScale Infrastructure ($54,500).',
          timestamp: '2026-11-23T18:20:00Z',
        },
      ],
    });
  }

  // 6. Projects & Schedule Engine
  if (urlPath === '/projects') {
    const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS);
    if (method === 'get') return ok(projects);
    if (method === 'post') {
      const body = parseBody(config);
      const clients = getStorage<MockClient[]>('clients', INITIAL_CLIENTS);
      const matchedClient = clients.find((c) => c.id === Number(body.clientId));
      const newProj: MockProject = {
        id: Date.now(),
        name: body.name || 'Untitled Project',
        description: body.description || '',
        clientId: Number(body.clientId) || 1,
        clientName: matchedClient?.name || 'Kite Retail Group',
        managerId: Number(body.managerId) || 2,
        managerName: 'Alex Mercer (Project Manager)',
        startDate: body.startDate || new Date().toISOString().split('T')[0],
        deadline: body.deadline || '2027-03-31',
        expectedCompletionDate: body.deadline || '2027-03-20',
        priority: body.priority || 'MEDIUM',
        status: body.status || 'PLANNED',
        progress: Number(body.progress) || 0,
        budget: Number(body.budget) || 250000,
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
      };
      projects.unshift(newProj);
      setStorage('projects', projects);
      return ok(newProj, 201);
    }
  }

  const projectDetailMatch = urlPath.match(/^\/projects\/(\d+)$/);
  if (projectDetailMatch) {
    const id = Number(projectDetailMatch[1]);
    const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS);
    const idx = projects.findIndex((p) => p.id === id);
    if (method === 'get') return ok(idx !== -1 ? projects[idx] : projects[0]);
    if (method === 'put') {
      const body = parseBody(config);
      if (idx !== -1) {
        const clients = getStorage<MockClient[]>('clients', INITIAL_CLIENTS);
        const matchedClient = clients.find((c) => c.id === Number(body.clientId));
        projects[idx] = {
          ...projects[idx],
          ...body,
          clientId: body.clientId ? Number(body.clientId) : projects[idx].clientId,
          clientName: matchedClient?.name || projects[idx].clientName,
          updatedAt: new Date().toISOString(),
        };
        setStorage('projects', projects);
        return ok(projects[idx]);
      }
      return ok(body);
    }
    if (method === 'delete') {
      setStorage('projects', projects.filter((p) => p.id !== id));
      return ok({ message: 'Project deleted successfully' });
    }
  }

  const ganttMatch = urlPath.match(/^\/projects\/(\d+)\/gantt$/);
  if (ganttMatch) {
    const id = Number(ganttMatch[1]);
    const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS);
    const project = projects.find((p) => p.id === id) || projects[0];
    const cpm = computeCpmForProject(id);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS).filter((t) => t.projectId === project.id);

    const ganttTasks = tasks.map((t) => {
      const cpmItem = cpm.tasks.find((c) => c.taskId === t.id);
      return {
        id: t.id,
        name: t.name,
        startDate: t.plannedStartDate || project.startDate,
        finishDate: t.plannedFinishDate || addDays(project.startDate, t.estimatedDuration || 5),
        duration: t.estimatedDuration || 5,
        progress: t.progress || 0,
        status: t.status,
        critical: cpmItem ? cpmItem.critical : t.priority === 'CRITICAL',
        delayed: t.id === 3 || t.id === 8,
        delayDays: t.id === 3 ? 2 : t.id === 8 ? 4 : 0,
        totalSlack: cpmItem ? cpmItem.totalSlack : 2,
        dependencies: t.predecessorTaskIds || [],
        assignees: [t.assignedWorkerName || 'Unassigned'],
      };
    });

    return ok({
      projectId: project.id,
      projectName: project.name,
      projectStartDate: project.startDate,
      projectDeadline: project.deadline,
      expectedCompletionDate: cpm.earliestProjectedCompletion,
      deadlineStatus: project.id === 2 ? 'AT_RISK' : 'ON_TRACK',
      currentDate: '2026-11-24',
      tasks: ganttTasks,
    });
  }

  const cpmMatch = urlPath.match(/^\/projects\/(\d+)\/critical-path$/);
  if (cpmMatch) {
    return ok(computeCpmForProject(Number(cpmMatch[1])));
  }

  const scheduleRecalcMatch = urlPath.match(/^\/projects\/(\d+)\/schedule\/recalculate$/);
  if (scheduleRecalcMatch && method === 'post') {
    return ok({ message: 'Deterministic CPM schedule recalculated cleanly.' });
  }

  const scheduleMatch = urlPath.match(/^\/projects\/(\d+)\/schedule$/);
  if (scheduleMatch) {
    const id = Number(scheduleMatch[1]);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS).filter((t) => t.projectId === id);
    const scheduleTasks = tasks.map((t) => ({
      id: t.id,
      name: t.name,
      estimatedDuration: t.estimatedDuration,
      plannedStartDate: t.plannedStartDate,
      plannedFinishDate: t.plannedFinishDate,
      status: t.status,
      assignments: t.assignedWorkerId
        ? [
            {
              id: 500 + t.id,
              taskId: t.id,
              assignmentType: 'WORKER',
              workerId: t.assignedWorkerId,
              workerName: t.assignedWorkerName,
            },
          ]
        : [],
    }));
    const conflicts =
      id === 1 || id === 2
        ? [
            {
              resource: 'Arjun Patel',
              conflictingTask1: 'Payment Gateway & Conflict Detection API',
              conflictingTask2: 'Hardware Security Module (HSM) Cluster Provisioning',
              overlapStart: '2026-11-19',
              overlapEnd: '2026-11-28',
            },
          ]
        : [];
    return ok({ projectId: id, tasks: scheduleTasks, conflicts });
  }

  const delayImpactMatch = urlPath.match(/^\/projects\/(\d+)\/delay-impact$/);
  if (delayImpactMatch) {
    return ok(buildDelayImpactForProject(Number(delayImpactMatch[1])));
  }

  const baselineMatch = urlPath.match(/^\/projects\/(\d+)\/baseline$/);
  if (baselineMatch && method === 'post') {
    const id = Number(baselineMatch[1]);
    const cpm = computeCpmForProject(id);
    const baselines = getStorage<Record<number, string>>('baselines', {});
    baselines[id] = cpm.earliestProjectedCompletion;
    setStorage('baselines', baselines);
    return ok({ projectId: id, baselineCompletionDate: baselines[id] });
  }

  const taskDelayMatch = urlPath.match(/^\/tasks\/(\d+)\/delays$/);
  if (taskDelayMatch && method === 'post') {
    const taskId = Number(taskDelayMatch[1]);
    const body = parseBody(config);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
    const task = tasks.find((t) => t.id === taskId);
    const delays = getStorage<any[]>('task_delays', INITIAL_TASK_DELAYS);
    const newDelay = {
      id: Date.now(),
      taskId,
      taskName: task?.name || `Task #${taskId}`,
      delayDurationDays: Number(body.delayDurationDays) || 1,
      delayReason: body.delayReason || 'SCOPE_EXPANSION',
      reportedDate: new Date().toISOString().split('T')[0],
      updatedExpectedFinish: addDays(task?.plannedFinishDate || '2026-12-01', Number(body.delayDurationDays) || 1),
      notes: body.notes || 'Reported via Delay Impact workspace',
      reportedBy: 'Rishi Anand',
      status: 'CONFIRMED',
      createdAt: new Date().toISOString(),
    };
    delays.unshift(newDelay);
    setStorage('task_delays', delays);
    return ok(newDelay, 201);
  }

  const icsMatch = urlPath.match(/^\/projects\/(\d+)(?:\/export)?\/calendar\.ics$/);
  if (icsMatch) {
    const id = Number(icsMatch[1]);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS).filter((t) => t.projectId === id);
    const events = tasks
      .map(
        (t) =>
          `BEGIN:VEVENT\nUID:syncora-task-${t.id}@syncora.app\nSUMMARY:${t.name}\nDTSTART:${(t.plannedStartDate || '2026-11-01').replace(/-/g, '')}\nDTEND:${(t.plannedFinishDate || '2026-11-10').replace(/-/g, '')}\nEND:VEVENT`
      )
      .join('\n');
    return okBlob(`BEGIN:VCALENDAR\nVERSION:2.0\nPRODID:-//SYNCORA//Demo//EN\n${events}\nEND:VCALENDAR\n`, 'text/calendar');
  }

  const csvExportMatch = urlPath.match(/^\/projects\/(\d+)\/exports\/(tasks|assignments|delays)\.csv$/);
  if (csvExportMatch) {
    const projId = Number(csvExportMatch[1]);
    const kind = csvExportMatch[2];
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS).filter((t) => t.projectId === projId);
    if (kind === 'tasks') {
      const rows = ['ID,Name,Status,Priority,Start,Finish,Assignee', ...tasks.map((t) => `${t.id},"${t.name}",${t.status},${t.priority},${t.plannedStartDate},${t.plannedFinishDate},"${t.assignedWorkerName || ''}"`)];
      return okBlob(rows.join('\n'), 'text/csv');
    }
    if (kind === 'assignments') {
      const rows = ['TaskId,TaskName,Worker,Status', ...tasks.map((t) => `${t.id},"${t.name}","${t.assignedWorkerName || 'Unassigned'}",${t.status}`)];
      return okBlob(rows.join('\n'), 'text/csv');
    }
    const delays = getStorage<any[]>('task_delays', INITIAL_TASK_DELAYS);
    const rows = ['Id,TaskName,Days,Reason,ReportedDate', ...delays.map((d) => `${d.id},"${d.taskName}",${d.delayDurationDays},${d.delayReason},${d.reportedDate}`)];
    return okBlob(rows.join('\n'), 'text/csv');
  }

  // Optimization & Recommendations
  const optRunsMatch = urlPath.match(/^\/projects\/(\d+)\/optimization\/runs$/);
  if (optRunsMatch) {
    const projectId = Number(optRunsMatch[1]);
    const runs = getStorage<any[]>('opt_runs', INITIAL_OPTIMIZATION_RUNS);
    if (method === 'get') {
      const filtered = runs.filter((r) => r.projectId === projectId);
      return ok(filtered.length ? filtered : [runs[0]]);
    }
    if (method === 'post') {
      const body = parseBody(config);
      const newRun = {
        id: Date.now(),
        projectId,
        projectName: getStorage<MockProject[]>('projects', INITIAL_PROJECTS).find((p) => p.id === projectId)?.name || 'Project',
        initiatedBy: 'Rishi Anand',
        selectedObjective: body.objective || body.selectedObjective || 'MINIMIZE_DEADLINE_MISS_AND_CONFLICTS',
        status: 'COMPLETED',
        candidatesEvaluated: 16,
        feasibleCandidatesCount: 3,
        inputScheduleVersion: 'v2.5-live',
        createdAt: new Date().toISOString(),
      };
      runs.unshift(newRun);
      setStorage('opt_runs', runs);

      const alts = getStorage<any[]>('opt_alts', INITIAL_ALTERNATIVES);
      const recs = getStorage<any[]>('opt_recs', INITIAL_RECOMMENDATIONS);
      const altId = Date.now() + 1;
      const newAlt = {
        ...INITIAL_ALTERNATIVES[0],
        id: altId,
        optimizationRunId: newRun.id,
        title: 'Fresh Heuristic Rebalance Plan',
      };
      alts.unshift(newAlt);
      setStorage('opt_alts', alts);

      recs.unshift({
        id: Date.now() + 2,
        projectId,
        optimizationRunId: newRun.id,
        alternativeId: altId,
        category: 'RESOURCE_REALLOCATION',
        summary: 'Rebalance critical worker bandwidth across concurrent tasks',
        explanation: 'Evaluated skill compatibility and non-critical slack buffers across team members.',
        estimatedImpact: 'Reduces resource contention by 100% with 0 deadline slip.',
        status: 'PROPOSED',
        createdAt: new Date().toISOString(),
        alternative: newAlt,
      });
      setStorage('opt_recs', recs);

      const logs = getStorage<any[]>('opt_logs', INITIAL_AUDIT_LOGS);
      logs.unshift({
        id: Date.now() + 3,
        action: 'OPTIMIZATION_RUN_EXECUTED',
        performedBy: 'Rishi Anand',
        details: `Generated feasible candidate alternatives for project #${projectId}.`,
        createdAt: new Date().toISOString(),
      });
      setStorage('opt_logs', logs);
      return ok(newRun, 201);
    }
  }

  const runAltsMatch = urlPath.match(/^\/optimization\/runs\/(\d+)\/alternatives$/);
  if (runAltsMatch) {
    const runId = Number(runAltsMatch[1]);
    const alts = getStorage<any[]>('opt_alts', INITIAL_ALTERNATIVES);
    const matching = alts.filter((a) => a.optimizationRunId === runId);
    return ok(matching.length ? matching : INITIAL_ALTERNATIVES);
  }

  const projRecsMatch = urlPath.match(/^\/projects\/(\d+)\/recommendations$/);
  if (projRecsMatch) {
    const recs = getStorage<any[]>('opt_recs', INITIAL_RECOMMENDATIONS);
    return ok(recs);
  }

  const auditLogsMatch = urlPath.match(/^\/projects\/(\d+)\/optimization\/audit-logs$/);
  if (auditLogsMatch) {
    return ok(getStorage<any[]>('opt_logs', INITIAL_AUDIT_LOGS));
  }

  const recDecisionMatch = urlPath.match(/^\/recommendations\/(\d+)\/(approve|reject|apply)$/);
  if (recDecisionMatch && method === 'post') {
    const recId = Number(recDecisionMatch[1]);
    const action = recDecisionMatch[2];
    const recs = getStorage<any[]>('opt_recs', INITIAL_RECOMMENDATIONS);
    const idx = recs.findIndex((r) => r.id === recId);
    const nextStatus = action === 'approve' ? 'APPROVED' : action === 'reject' ? 'REJECTED' : 'APPLIED';
    if (idx !== -1) {
      recs[idx].status = nextStatus;
      if (action === 'approve') {
        recs[idx].approvedBy = 'Rishi Anand';
        recs[idx].approvedAt = new Date().toISOString();
      }
      if (action === 'apply') {
        recs[idx].appliedAt = new Date().toISOString();
      }
      setStorage('opt_recs', recs);
    }
    const logs = getStorage<any[]>('opt_logs', INITIAL_AUDIT_LOGS);
    logs.unshift({
      id: Date.now(),
      action: `RECOMMENDATION_${nextStatus}`,
      performedBy: 'Rishi Anand',
      details: `Recommendation #${recId} transitioned to ${nextStatus}.`,
      createdAt: new Date().toISOString(),
    });
    setStorage('opt_logs', logs);
    return ok(idx !== -1 ? recs[idx] : { id: recId, status: nextStatus });
  }

  const resRecsMatch = urlPath.match(/^\/tasks\/(\d+)\/resource-recommendations$/);
  if (resRecsMatch) {
    const taskId = Number(resRecsMatch[1]);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
    const workers = getStorage<MockWorker[]>('workers', INITIAL_WORKERS);
    const vendors = getStorage<MockVendor[]>('vendors', INITIAL_VENDORS);
    const task = tasks.find((t) => t.id === taskId) || tasks[0];

    return ok({
      taskId: task.id,
      taskName: task.name,
      durationDays: task.estimatedDuration,
      requiredSkills: task.assignedWorkerSkills || 'System Architecture, React, TypeScript',
      plannedStartDate: task.plannedStartDate || '2026-11-19',
      plannedFinishDate: task.plannedFinishDate || '2026-11-28',
      currentAssignee: task.assignedWorkerName || 'Unassigned',
      currentAssigneeType: 'WORKER',
      candidateWorkers: workers.map((w, idx) => ({
        id: w.id,
        name: w.name,
        type: 'WORKER',
        skillsOrServices: w.skills,
        experience: w.experience,
        dailyCapacity: w.dailyCapacity,
        available: w.status === 'AVAILABLE',
        activeAssignmentsCount: w.activeAssignedTasks || 1,
        hasRequiredSkills: idx < 3,
        suitabilityScore: Math.max(62, 95 - idx * 7),
        recommendationReason:
          w.status === 'AVAILABLE'
            ? `Strong skill match with available ${w.dailyCapacity}h/day bandwidth.`
            : 'Currently allocated on overlapping critical sprint work.',
      })),
      candidateVendors: vendors.map((v, idx) => ({
        id: v.id,
        name: v.name,
        type: 'VENDOR',
        skillsOrServices: v.services,
        available: true,
        activeAssignmentsCount: idx + 1,
        hasRequiredSkills: idx === 0,
        suitabilityScore: 84 - idx * 8,
        recommendationReason: 'Verified vendor SLA with 94%+ on-time historical reliability.',
      })),
    });
  }

  // 7. Tasks & Dependencies
  if (urlPath === '/tasks') {
    const tasks = enrichTasksWithEdges(getStorage<MockTask[]>('tasks', INITIAL_TASKS));
    const projFilter = query.get('projectId');
    if (method === 'get') {
      return ok(projFilter ? tasks.filter((t) => t.projectId === Number(projFilter)) : tasks);
    }
    if (method === 'post') {
      const body = parseBody(config);
      const workers = getStorage<MockWorker[]>('workers', INITIAL_WORKERS);
      const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS);
      const matchedWorker = workers.find((w) => w.id === Number(body.assignedWorkerId));
      const matchedProj = projects.find((p) => p.id === Number(body.projectId || 1));
      const rawTasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
      const start = body.startDate || body.plannedStartDate || '2026-12-01';
      const finish = body.deadline || body.plannedFinishDate || addDays(start, Number(body.estimatedDuration) || 5);
      const newTask: MockTask = {
        id: Date.now(),
        projectId: matchedProj?.id || 1,
        projectName: matchedProj?.name || 'E-Commerce Platform',
        name: body.name || 'New Task',
        description: body.description || '',
        estimatedDuration: Number(body.estimatedDuration) || 5,
        startDate: start,
        deadline: finish,
        plannedStartDate: start,
        plannedFinishDate: finish,
        priority: body.priority || 'MEDIUM',
        status: body.status === 'PLANNED' ? 'TODO' : body.status || 'TODO',
        assignedWorkerId: matchedWorker?.id,
        assignedWorkerName: matchedWorker?.name,
        assignedWorkerSkills: matchedWorker?.skills,
        predecessorTaskIds: body.predecessorTaskIds || [],
        progress: Number(body.progress) || 0,
      };
      rawTasks.push(newTask);
      setStorage('tasks', rawTasks);
      return ok(enrichTasksWithEdges(rawTasks).find((t) => t.id === newTask.id) || newTask, 201);
    }
  }

  const taskCompleteMatch = urlPath.match(/^\/tasks\/(\d+)\/complete$/);
  if (taskCompleteMatch && method === 'post') {
    const id = Number(taskCompleteMatch[1]);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
    const idx = tasks.findIndex((t) => t.id === id);
    if (idx !== -1) {
      tasks[idx] = { ...tasks[idx], status: 'COMPLETED', progress: 100 };
      setStorage('tasks', tasks);
      return ok(tasks[idx]);
    }
    return ok({ message: 'Task completed' });
  }

  const depDetailsMatch = urlPath.match(/^\/tasks\/(\d+)\/dependency-details$/);
  if (depDetailsMatch) {
    const taskId = Number(depDetailsMatch[1]);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
    const edges = buildDependencyEdges(tasks);
    const gates = getStorage<any[]>('approval_gates', INITIAL_APPROVAL_GATES);
    const task = tasks.find((t) => t.id === taskId) || tasks[0];

    const preds = edges
      .filter((e) => e.taskId === task.id)
      .map((e) => {
        const pt = tasks.find((x) => x.id === e.predecessorTaskId);
        const blocking = Boolean(pt && pt.status !== 'COMPLETED');
        return {
          dependencyId: e.id,
          taskId: e.predecessorTaskId,
          taskName: pt?.name || `Task #${e.predecessorTaskId}`,
          status: pt?.status || 'TODO',
          progress: pt?.progress ?? 0,
          estimatedDuration: pt?.estimatedDuration || 5,
          plannedStartDate: pt?.plannedStartDate,
          plannedFinishDate: pt?.plannedFinishDate,
          dependencyType: e.dependencyType || 'FINISH_TO_START',
          blocking,
          isBlocking: blocking,
        };
      });

    const succs = edges
      .filter((e) => e.predecessorTaskId === task.id)
      .map((e) => {
        const st = tasks.find((x) => x.id === e.taskId);
        return {
          dependencyId: e.id,
          taskId: e.taskId,
          taskName: st?.name || `Task #${e.taskId}`,
          status: st?.status || 'TODO',
          progress: st?.progress ?? 0,
          estimatedDuration: st?.estimatedDuration || 5,
          plannedStartDate: st?.plannedStartDate,
          plannedFinishDate: st?.plannedFinishDate,
          dependencyType: e.dependencyType || 'FINISH_TO_START',
        };
      });

    const taskGates = gates
      .filter((g) => g.taskId === task.id)
      .map((g) => ({
        gateId: g.id,
        deliverableId: g.deliverableId,
        deliverableName: g.deliverableName,
        deliverableStatus: g.deliverableStatus,
        gateType: g.gateType,
        isMandatory: g.isMandatory,
        satisfied: g.isSatisfied,
        isSatisfied: g.isSatisfied,
      }));

    const blockingReasons: string[] = [];
    preds.forEach((p) => {
      if (p.blocking) blockingReasons.push(`Predecessor "${p.taskName}" is ${p.status}`);
    });
    taskGates.forEach((g) => {
      if (g.isMandatory && !g.satisfied) {
        blockingReasons.push(`Mandatory ${g.gateType.replace('_', ' ')} on "${g.deliverableName}" is pending approval`);
      }
    });

    const isBlocked = blockingReasons.length > 0;
    return ok({
      taskId: task.id,
      taskName: task.name,
      projectId: task.projectId,
      projectName: task.projectName || 'Project',
      status: task.status,
      progress: task.progress ?? 0,
      blocked: isBlocked,
      isBlocked,
      blockingReasons,
      predecessors: preds,
      successors: succs,
      approvalGates: taskGates,
    });
  }

  const addDepMatch = urlPath.match(/^\/tasks\/(\d+)\/dependencies$/);
  if (addDepMatch && method === 'post') {
    const taskId = Number(addDepMatch[1]);
    const body = parseBody(config);
    const predId = Number(body.predecessorTaskId);
    if (!predId || predId === taskId) {
      return fail('A task cannot depend on itself.', 400);
    }
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
    const edges = buildDependencyEdges(tasks);
    if (edges.some((e) => e.taskId === taskId && e.predecessorTaskId === predId)) {
      return fail('Dependency already exists.', 400);
    }
    const newEdge = {
      id: Date.now(),
      projectId: tasks.find((t) => t.id === taskId)?.projectId || 1,
      taskId,
      predecessorTaskId: predId,
      dependencyType: body.dependencyType || 'FINISH_TO_START',
    };
    edges.push(newEdge);
    setStorage('dep_edges', edges);
    return ok(newEdge, 201);
  }

  const delDepMatch = urlPath.match(/^\/dependencies\/(\d+)$/);
  if (delDepMatch && method === 'delete') {
    const depId = Number(delDepMatch[1]);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
    const edges = buildDependencyEdges(tasks).filter((e) => e.id !== depId);
    setStorage('dep_edges', edges);
    return ok({ message: 'Dependency removed' });
  }

  const taskMatch = urlPath.match(/^\/tasks\/(\d+)$/);
  if (taskMatch) {
    const id = Number(taskMatch[1]);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
    const idx = tasks.findIndex((t) => t.id === id);
    if (method === 'get') return ok(idx !== -1 ? tasks[idx] : tasks[0]);
    if (method === 'put') {
      const body = parseBody(config);
      if (idx !== -1) {
        const workers = getStorage<MockWorker[]>('workers', INITIAL_WORKERS);
        const w = workers.find((x) => x.id === Number(body.assignedWorkerId));
        tasks[idx] = {
          ...tasks[idx],
          ...body,
          assignedWorkerId: w ? w.id : body.assignedWorkerId ?? tasks[idx].assignedWorkerId,
          assignedWorkerName: w ? w.name : tasks[idx].assignedWorkerName,
          assignedWorkerSkills: w ? w.skills : tasks[idx].assignedWorkerSkills,
          progress:
            body.status === 'COMPLETED'
              ? 100
              : body.progress !== undefined
                ? Number(body.progress)
                : tasks[idx].progress,
        };
        setStorage('tasks', tasks);
        return ok(tasks[idx]);
      }
      return ok(body);
    }
    if (method === 'delete') {
      setStorage('tasks', tasks.filter((t) => t.id !== id));
      return ok({ message: 'Task deleted successfully' });
    }
  }

  // 8. Workers
  if (urlPath === '/workers') {
    const workers = getStorage<MockWorker[]>('workers', INITIAL_WORKERS);
    if (method === 'get') return ok(workers);
    if (method === 'post') {
      const body = parseBody(config);
      const newWorker: MockWorker = {
        id: Date.now(),
        name: body.name || 'New Engineer',
        email: body.email || 'engineer@nexora.example',
        skills: body.skills || 'Software Engineering',
        experience: Number(body.experience) || 2,
        dailyCapacity: Number(body.dailyCapacity) || 8,
        status: body.status === 'UNAVAILABLE' ? 'UNAVAILABLE' : 'AVAILABLE',
        activeAssignedTasks: 0,
        activeTaskCount: 0,
      };
      workers.push(newWorker);
      setStorage('workers', workers);
      return ok(newWorker, 201);
    }
  }

  const workerMatch = urlPath.match(/^\/workers\/(\d+)$/);
  if (workerMatch) {
    const id = Number(workerMatch[1]);
    const workers = getStorage<MockWorker[]>('workers', INITIAL_WORKERS);
    const idx = workers.findIndex((w) => w.id === id);
    if (method === 'put') {
      const body = parseBody(config);
      if (idx !== -1) {
        workers[idx] = {
          ...workers[idx],
          ...body,
          experience: body.experience !== undefined ? Number(body.experience) : workers[idx].experience,
        };
        setStorage('workers', workers);
        return ok(workers[idx]);
      }
      return ok(body);
    }
    if (method === 'delete') {
      setStorage('workers', workers.filter((w) => w.id !== id));
      return ok({ message: 'Worker deleted successfully' });
    }
  }

  // 9. Clients
  if (urlPath === '/clients') {
    const clients = getStorage<MockClient[]>('clients', INITIAL_CLIENTS);
    const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS);
    if (method === 'get') {
      return ok(
        clients.map((c) => {
          const linked = projects.filter((p) => p.clientId === c.id);
          return {
            ...c,
            projectCount: linked.length,
            activeProjectCount: linked.filter((p) => p.status === 'IN_PROGRESS' || p.status === 'PLANNED').length,
          };
        })
      );
    }
    if (method === 'post') {
      const body = parseBody(config);
      const newClient: MockClient = {
        id: Date.now(),
        name: body.name || 'New Client Corp',
        company: body.company || body.name || 'New Client Company',
        email: body.email || 'client@example.com',
        phone: body.phone || '+1 (555) 000-0000',
        address: body.address || '',
        status: 'ACTIVE',
        projectCount: 0,
        activeProjectCount: 0,
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
      };
      clients.push(newClient);
      setStorage('clients', clients);
      return ok(newClient, 201);
    }
  }

  const clientDetailsMatch = urlPath.match(/^\/clients\/(\d+)\/details$/);
  if (clientDetailsMatch) {
    const id = Number(clientDetailsMatch[1]);
    const clients = getStorage<MockClient[]>('clients', INITIAL_CLIENTS);
    const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS).filter((p) => p.clientId === id);
    const deliverables = getStorage<any[]>('deliverables', INITIAL_DELIVERABLES).filter((d) =>
      projects.some((p) => p.id === d.projectId)
    );
    const client = clients.find((c) => c.id === id) || clients[0];

    return ok({
      ...client,
      totalProjects: projects.length,
      activeProjects: projects.filter((p) => p.status === 'IN_PROGRESS' || p.status === 'PLANNED').length,
      projects: projects.map((p) => ({
        id: p.id,
        name: p.name,
        description: p.description,
        status: p.status,
        priority: p.priority,
        progress: p.progress,
        startDate: p.startDate,
        deadline: p.deadline,
        expectedCompletionDate: p.expectedCompletionDate,
        managerId: p.managerId,
        managerName: p.managerName,
      })),
      deliverables: deliverables.map((d) => ({
        id: d.id,
        projectId: d.projectId,
        projectName: d.projectName,
        name: d.name,
        description: d.description,
        deliverableType: d.deliverableType,
        status: d.status,
        requiredSubmissionDate: d.requiredSubmissionDate,
        actualSubmissionDate: d.actualSubmissionDate,
        currentVersionNumber: d.currentVersionNumber,
      })),
    });
  }

  const clientArchiveMatch = urlPath.match(/^\/clients\/(\d+)\/archive$/);
  if (clientArchiveMatch && method === 'put') {
    const id = Number(clientArchiveMatch[1]);
    const clients = getStorage<MockClient[]>('clients', INITIAL_CLIENTS);
    const idx = clients.findIndex((c) => c.id === id);
    if (idx !== -1) {
      clients[idx].status = clients[idx].status === 'ARCHIVED' ? 'ACTIVE' : 'ARCHIVED';
      clients[idx].updatedAt = new Date().toISOString();
      setStorage('clients', clients);
      return ok(clients[idx]);
    }
    return ok({ message: 'Client status updated' });
  }

  const clientMatch = urlPath.match(/^\/clients\/(\d+)$/);
  if (clientMatch) {
    const id = Number(clientMatch[1]);
    const clients = getStorage<MockClient[]>('clients', INITIAL_CLIENTS);
    const idx = clients.findIndex((c) => c.id === id);
    if (method === 'put') {
      const body = parseBody(config);
      if (idx !== -1) {
        clients[idx] = { ...clients[idx], ...body, updatedAt: new Date().toISOString() };
        setStorage('clients', clients);
        return ok(clients[idx]);
      }
      return ok(body);
    }
    if (method === 'delete') {
      setStorage('clients', clients.filter((c) => c.id !== id));
      return ok({ message: 'Client deleted' });
    }
  }

  // 10. Vendors & CSV Import
  if (urlPath === '/vendors') {
    const vendors = getStorage<MockVendor[]>('vendors', INITIAL_VENDORS);
    if (method === 'get') return ok(vendors);
    if (method === 'post') {
      const body = parseBody(config);
      const newVendor: MockVendor = {
        id: Date.now(),
        name: body.name || 'New Supplier',
        company: body.company || body.name || 'New Supplier Inc',
        email: body.email || 'supplier@example.com',
        phone: body.phone || '+1 (800) 000-0000',
        services: body.services || 'General Services',
        status: 'ACTIVE',
        rating: 5.0,
      };
      vendors.push(newVendor);
      setStorage('vendors', vendors);
      return ok(newVendor, 201);
    }
  }

  if (urlPath === '/vendors/import/preview' && method === 'post') {
    const form = parseBody(config);
    const vendors = getStorage<MockVendor[]>('vendors', INITIAL_VENDORS);
    let text = '';
    if (typeof FormData !== 'undefined' && form instanceof FormData) {
      const file = form.get('file');
      if (file instanceof File) {
        text = await file.text();
      }
    }
    const lines = text
      .split(/\r?\n/)
      .map((l) => l.trim())
      .filter(Boolean);
    const validRecords: any[] = [];
    const errors: any[] = [];
    const dataLines = lines.length > 1 && lines[0].toLowerCase().includes('name') ? lines.slice(1) : lines;
    dataLines.forEach((line, idx) => {
      const cols = line.split(',').map((c) => c.trim().replace(/^"|"$/g, ''));
      const [name, company, email, phone, services] = cols;
      if (!name || !email) {
        errors.push({
          rowNumber: idx + 1,
          field: !name ? 'name' : 'email',
          errorMessage: !name ? 'Vendor name is required' : 'Email address is required',
          rawContent: line,
        });
      } else {
        validRecords.push({
          rowNumber: idx + 1,
          name,
          company: company || name,
          email,
          phone: phone || '+1 (800) 555-0100',
          services: services || 'Enterprise Services',
          duplicateInDatabase: vendors.some((v) => v.email.toLowerCase() === email.toLowerCase()),
        });
      }
    });
    return ok({
      totalRows: dataLines.length,
      validRowsCount: validRecords.length,
      errorRowsCount: errors.length,
      validRecords,
      errors,
    });
  }

  if (urlPath === '/vendors/import/confirm' && method === 'post') {
    const body = parseBody(config);
    const rows = Array.isArray(body) ? body : body.validRecords || body.vendors || [];
    const vendors = getStorage<MockVendor[]>('vendors', INITIAL_VENDORS);
    rows.forEach((r: any, i: number) => {
      if (!vendors.some((v) => v.email.toLowerCase() === String(r.email || '').toLowerCase())) {
        vendors.push({
          id: Date.now() + i,
          name: r.name,
          company: r.company || r.name,
          email: r.email,
          phone: r.phone || '',
          services: r.services || '',
          status: 'ACTIVE',
          rating: 4.5,
        });
      }
    });
    setStorage('vendors', vendors);
    return ok({ importedCount: rows.length, message: 'Vendors imported successfully' });
  }

  const vendorMatch = urlPath.match(/^\/vendors\/(\d+)$/);
  if (vendorMatch) {
    const id = Number(vendorMatch[1]);
    const vendors = getStorage<MockVendor[]>('vendors', INITIAL_VENDORS);
    const idx = vendors.findIndex((v) => v.id === id);
    if (method === 'put') {
      const body = parseBody(config);
      if (idx !== -1) {
        vendors[idx] = { ...vendors[idx], ...body };
        setStorage('vendors', vendors);
        return ok(vendors[idx]);
      }
      return ok(body);
    }
    if (method === 'delete') {
      setStorage('vendors', vendors.filter((v) => v.id !== id));
      return ok({ message: 'Vendor deleted successfully' });
    }
  }

  // 11. Portfolio Analytics & Historical ML Risk
  if (urlPath === '/analytics/portfolio') {
    const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS);
    return ok({
      totalProjects: projects.length,
      activeProjects: projects.filter((p) => p.status === 'IN_PROGRESS').length,
      completedProjects: projects.filter((p) => p.status === 'COMPLETED').length,
      onHoldProjects: projects.filter((p) => p.status === 'ON_HOLD').length,
      cancelledProjects: projects.filter((p) => p.status === 'CANCELLED').length,
      projectsForecastToMissDeadlines: projects.some((p) => p.id === 2) ? 1 : 0,
      projectsMeetingDeadlines: Math.max(1, projects.length - 1),
      historicalOnTimeDeliveryRatePercent: 87.5,
      averageScheduleVarianceDays: 1.4,
      totalOverdueTasks: 2,
      resourceUtilizationPercent: 84.2,
      vendorDeliveryReliabilityPercent: 93.3,
      reportingPeriodStart: '2026-09-01',
      reportingPeriodEnd: '2026-12-31',
      metricFormulas: {
        onTimeRate: 'Completed Projects / On-Schedule Completed * 100',
        utilization: 'Assigned Task Hours / Available 8h Shift Capacity',
        vendorReliability: 'On-Time Delivery Challans / Total Logged Deliveries',
      },
    });
  }

  if (urlPath === '/analytics/projects/performance') {
    const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
    return ok(
      projects.map((p) => {
        const pt = tasks.filter((t) => t.projectId === p.id);
        const completed = pt.filter((t) => t.status === 'COMPLETED').length;
        const overdue = pt.filter((t) => t.status === 'BLOCKED').length;
        return {
          projectId: p.id,
          projectName: p.name,
          projectCode: `PRJ-${String(p.id).padStart(3, '0')}`,
          clientName: p.clientName,
          managerName: p.managerName,
          status: p.status,
          priority: p.priority,
          plannedStartDate: p.startDate,
          plannedFinishDate: p.deadline,
          expectedCompletionDate: p.expectedCompletionDate || p.deadline,
          actualCompletionDate: p.status === 'COMPLETED' ? p.expectedCompletionDate || p.deadline : null,
          deadline: p.deadline,
          scheduleVarianceDays: p.id === 2 ? 4 : p.id === 1 ? -14 : -1,
          delayStatus: p.id === 2 ? 'FORECAST_MISS' : p.id === 1 ? 'AT_RISK' : 'ON_TRACK',
          totalTasks: pt.length,
          completedTasks: completed,
          overdueTasks: overdue,
          progressPercent: p.progress,
          hasActiveConflict: p.id === 1,
          hasCriticalPathDelay: p.id === 2,
          hasVendorDelay: p.id === 2,
          mlDelayRiskScore: p.id === 2 ? 0.78 : p.id === 1 ? 0.42 : 0.14,
        };
      })
    );
  }

  if (urlPath === '/analytics/resources/utilization') {
    const workers = getStorage<MockWorker[]>('workers', INITIAL_WORKERS);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
    const workerUtilizations = workers.map((w, idx) => {
      const assigned = tasks.filter((t) => t.assignedWorkerId === w.id && t.status !== 'COMPLETED');
      const assignedHours = Math.max(40, assigned.length * 48 + idx * 12);
      const availableHours = 160;
      const pct = Number(((assignedHours / availableHours) * 100).toFixed(1));
      const cat = pct > 100 ? 'OVERALLOCATED' : pct >= 70 ? 'OPTIMAL' : pct > 0 ? 'UNDERUTILIZED' : 'IDLE';
      return {
        workerId: w.id,
        workerName: w.name,
        role: w.skills.split(',')[0] || 'Engineer',
        email: w.email,
        assignedTasksCount: assigned.length,
        assignedWorkingHours: assignedHours,
        availableWorkingHours: availableHours,
        utilizationPercent: pct,
        utilizationCategory: cat,
        activeConflictsCount: w.id === 2 ? 1 : 0,
      };
    });

    return ok({
      reportingPeriodStart: '2026-11-01',
      reportingPeriodEnd: '2026-11-30',
      totalTrackedWorkers: workerUtilizations.length,
      totalAssignedHours: workerUtilizations.reduce((s, x) => s + x.assignedWorkingHours, 0),
      totalAvailableHours: workerUtilizations.reduce((s, x) => s + x.availableWorkingHours, 0),
      portfolioUtilizationPercent: 84.2,
      overallocatedWorkersCount: workerUtilizations.filter((x) => x.utilizationCategory === 'OVERALLOCATED').length,
      underutilizedWorkersCount: workerUtilizations.filter((x) => x.utilizationCategory === 'UNDERUTILIZED').length,
      optimalWorkersCount: workerUtilizations.filter((x) => x.utilizationCategory === 'OPTIMAL').length,
      idleWorkersCount: 0,
      workerUtilizations,
      formulaDefinition: 'Utilization % = (Scheduled Working Hours in Period / Standard 8h Weekday Capacity) * 100',
    });
  }

  if (urlPath === '/analytics/vendors/performance') {
    const vendors = getStorage<MockVendor[]>('vendors', INITIAL_VENDORS);
    const vendorPerformances = vendors.map((v, idx) => {
      const total = idx === 0 ? 12 : idx === 1 ? 8 : 6;
      const late = idx === 1 ? 2 : 0;
      const onTime = total - late;
      return {
        vendorId: v.id,
        vendorName: v.name,
        contactEmail: v.email,
        totalRecordedDeliveries: total,
        onTimeDeliveries: onTime,
        lateDeliveries: late,
        reliabilityRatePercent: Number(((onTime / total) * 100).toFixed(1)),
        averageDeliveryDelayDays: late > 0 ? 3.5 : 0,
        outstandingCommitmentsCount: idx === 0 ? 1 : idx === 1 ? 2 : 0,
        sampleSizeReliable: total >= 5,
      };
    });

    return ok({
      totalVendorsTracked: vendorPerformances.length,
      totalRecordedDeliveries: 26,
      totalOnTimeDeliveries: 24,
      totalLateDeliveries: 2,
      portfolioReliabilityRatePercent: 92.3,
      averageDeliveryVarianceDays: 0.7,
      onTimeDeliveriesBucketCount: 24,
      minorDelayBucketCount: 1,
      moderateDelayBucketCount: 1,
      severeDelayBucketCount: 0,
      vendorPerformances,
      formulaDefinition: 'Reliability % = On-Time Verified Challans / Total Logged PO Deliveries',
    });
  }

  if (urlPath === '/analytics/projects/deadlines') {
    const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS);
    return ok({
      totalProjects: projects.length,
      meetingDeadlinesCount: Math.max(1, projects.length - 1),
      forecastMissingDeadlinesCount: 1,
      unresolvedConflictsProjectCount: 1,
      criticalPathDelayedProjectCount: 1,
      vendorDelayedProjectCount: 1,
      attentionRequiredProjectCount: 2,
      attentionRequiredProjects: [
        {
          projectId: 2,
          projectName: 'Enterprise Cloud Migration',
          clientName: 'Meridian FinBank',
          deadline: '2027-01-31',
          varianceDays: 4,
          reasons: ['CRITICAL_PATH_DELAY', 'VENDOR_DELIVERY_SLIP'],
        },
        {
          projectId: 1,
          projectName: 'E-Commerce Platform',
          clientName: 'Kite Retail Group',
          deadline: '2027-02-28',
          varianceDays: 0,
          reasons: ['RESOURCE_CONFLICT'],
        },
      ],
    });
  }

  if (urlPath === '/analytics/trends') {
    return ok({
      monthlyProjectCompletions: [
        { monthKey: '2026-07', totalCompleted: 3, deliveredOnTime: 3, deliveredLate: 0, averageVarianceDays: -1.5 },
        { monthKey: '2026-08', totalCompleted: 4, deliveredOnTime: 3, deliveredLate: 1, averageVarianceDays: 0.8 },
        { monthKey: '2026-09', totalCompleted: 5, deliveredOnTime: 4, deliveredLate: 1, averageVarianceDays: 0.4 },
        { monthKey: '2026-10', totalCompleted: 4, deliveredOnTime: 4, deliveredLate: 0, averageVarianceDays: -2.0 },
        { monthKey: '2026-11', totalCompleted: 3, deliveredOnTime: 3, deliveredLate: 0, averageVarianceDays: -1.0 },
      ],
      monthlyTaskCompletions: [
        { monthKey: '2026-07', completedTasksCount: 14 },
        { monthKey: '2026-08', completedTasksCount: 19 },
        { monthKey: '2026-09', completedTasksCount: 24 },
        { monthKey: '2026-10', completedTasksCount: 22 },
        { monthKey: '2026-11', completedTasksCount: 18 },
      ],
      delayReasonsBreakdown: {
        VENDOR_DELIVERY_SLIP: 2,
        DEPENDENCY_SLIP: 1,
        SCOPE_CLARIFICATION: 1,
      },
    });
  }

  if (urlPath === '/analytics/export/csv') {
    const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS);
    const csv = [
      'ProjectId,Name,Client,Status,Progress,StartDate,Deadline',
      ...projects.map((p) => `${p.id},"${p.name}","${p.clientName}",${p.status},${p.progress}%,${p.startDate},${p.deadline}`),
    ].join('\n');
    return okBlob(csv, 'text/csv');
  }

  if (urlPath === '/analytics/historical-outcomes') {
    return ok({
      totalCompletedTasks: 18,
      onTimeTasks: 15,
      delayedTasks: 3,
      onTimeRatePercent: 83.3,
      averageVarianceDays: 1.6,
      delayReasonsDistribution: {
        VENDOR_DELIVERY_SLIP: 2,
        SCOPE_CLARIFICATION: 1,
      },
      workerReliability: [
        { workerName: 'Maya Sharma', totalTasks: 6, delayedTasks: 0, onTimeRatePercent: 100 },
        { workerName: 'Arjun Patel', totalTasks: 5, delayedTasks: 2, onTimeRatePercent: 60 },
        { workerName: 'Elena Rostova', totalTasks: 4, delayedTasks: 0, onTimeRatePercent: 100 },
        { workerName: 'David Kim', totalTasks: 3, delayedTasks: 1, onTimeRatePercent: 66.7 },
      ],
    });
  }

  const delayRiskMatch = urlPath.match(/^\/projects\/(\d+)\/delay-risk$/);
  if (delayRiskMatch) {
    const projectId = Number(delayRiskMatch[1]);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS).filter((t) => t.projectId === projectId);
    const cpm = computeCpmForProject(projectId);
    return ok(
      tasks.map((t, idx) => {
        const cpmTask = cpm.tasks.find((c) => c.taskId === t.id);
        const onCrit = cpmTask?.critical ?? t.priority === 'CRITICAL';
        const score = t.status === 'COMPLETED' ? 0.05 : t.status === 'BLOCKED' ? 0.82 : onCrit ? 0.64 : 0.24 + idx * 0.05;
        const clamped = Math.min(0.95, Number(score.toFixed(2)));
        return {
          taskId: t.id,
          taskName: t.name,
          projectId,
          deterministicScheduleStatus: t.status === 'BLOCKED' ? 'BLOCKED' : onCrit ? 'CRITICAL_PATH' : 'ON_TRACK',
          deterministicSlackDays: cpmTask?.totalSlack ?? 2,
          isOnCriticalPath: onCrit,
          mlPredictionStatus: 'READY',
          delayRiskScore: clamped,
          riskLevel: clamped >= 0.7 ? 'HIGH' : clamped >= 0.4 ? 'MEDIUM' : 'LOW',
          modelVersion: 'rf-delay-v2.1-grounded',
          contributingFactors: [
            onCrit ? 'Zero deterministic total slack on Critical Path' : 'Positive schedule float absorbs minor variance',
            t.assignedWorkerName ? `Assignee historical load (${t.assignedWorkerName})` : 'Resource assignment active',
          ],
          limitations: 'Advisory ML signal calibrated against historical organization completion outcomes; deterministic CPM remains authoritative.',
        };
      })
    );
  }

  // 12. Cost & Procurement Management
  const costSummaryMatch = urlPath.match(/^\/projects\/(\d+)\/cost-summary$/);
  if (costSummaryMatch) {
    const projId = Number(costSummaryMatch[1]);
    const budgets = getStorage<Record<number, any>>('budgets', INITIAL_BUDGETS);
    const pos = getStorage<any[]>('purchase_orders', INITIAL_PURCHASE_ORDERS).filter((p) => p.projectId === projId);
    const expenses = getStorage<any[]>('expenses', INITIAL_EXPENSES).filter((e) => e.projectId === projId);

    const budgetObj = budgets[projId] || { approvedBudget: 350000, currency: 'USD' };
    const approvedBudget = Number(budgetObj.approvedBudget || 350000);
    const totalCommittedCost = pos.reduce((s, p) => s + Number(p.totalCommittedAmount || 0), 0);
    const totalActualCost = expenses.reduce((s, e) => s + Number(e.amount || 0), 0);
    const categoryBreakdown: Record<string, number> = {
      LABOR: 0,
      MATERIALS: 0,
      VENDOR_SERVICES: 0,
      EQUIPMENT: 0,
      TRANSPORTATION: 0,
      OTHER: 0,
    };
    expenses.forEach((e) => {
      const cat = e.category || 'OTHER';
      categoryBreakdown[cat] = (categoryBreakdown[cat] || 0) + Number(e.amount || 0);
    });

    const costVariance = approvedBudget - totalActualCost;
    const costVariancePercent = approvedBudget > 0 ? Number((((totalActualCost - approvedBudget) / approvedBudget) * 100).toFixed(1)) : 0;

    return ok({
      projectId: projId,
      projectName: getStorage<MockProject[]>('projects', INITIAL_PROJECTS).find((p) => p.id === projId)?.name || 'Project',
      currency: budgetObj.currency || 'USD',
      approvedBudget,
      totalCommittedCost,
      totalActualCost,
      remainingBudget: approvedBudget - totalActualCost,
      remainingCommittedBudget: approvedBudget - Math.max(totalActualCost, totalCommittedCost),
      costVariance,
      costVariancePercent,
      isOverBudget: totalActualCost > approvedBudget,
      categoryBreakdown,
    });
  }

  const budgetMatch = urlPath.match(/^\/projects\/(\d+)\/budget$/);
  if (budgetMatch) {
    const projId = Number(budgetMatch[1]);
    const budgets = getStorage<Record<number, any>>('budgets', INITIAL_BUDGETS);
    if (method === 'get') {
      return ok(
        budgets[projId] || {
          projectId: projId,
          initialBudget: 300000,
          approvedBudget: 300000,
          currency: 'USD',
          status: 'DRAFT',
          notes: 'Initialized baseline budget',
        }
      );
    }
    if (method === 'post') {
      const body = parseBody(config);
      budgets[projId] = {
        id: projId,
        projectId: projId,
        initialBudget: Number(body.initialBudget || 300000),
        approvedBudget: Number(body.initialBudget || 300000),
        currency: body.currency || 'USD',
        status: 'DRAFT',
        notes: body.notes || '',
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
      };
      setStorage('budgets', budgets);
      return ok(budgets[projId], 201);
    }
  }

  const budgetApproveMatch = urlPath.match(/^\/projects\/(\d+)\/budget\/approve$/);
  if (budgetApproveMatch && method === 'post') {
    const projId = Number(budgetApproveMatch[1]);
    const budgets = getStorage<Record<number, any>>('budgets', INITIAL_BUDGETS);
    if (budgets[projId]) {
      budgets[projId].status = 'APPROVED';
      budgets[projId].updatedAt = new Date().toISOString();
      setStorage('budgets', budgets);
    }
    return ok(budgets[projId] || { projectId: projId, status: 'APPROVED' });
  }

  const budgetRevsMatch = urlPath.match(/^\/projects\/(\d+)\/budget\/revisions$/);
  if (budgetRevsMatch) {
    const projId = Number(budgetRevsMatch[1]);
    const revsMap = getStorage<Record<number, any[]>>('budget_revisions', INITIAL_BUDGET_REVISIONS);
    const list = revsMap[projId] || [];
    if (method === 'get') return ok(list);
    if (method === 'post') {
      const body = parseBody(config);
      const budgets = getStorage<Record<number, any>>('budgets', INITIAL_BUDGETS);
      const prev = budgets[projId]?.approvedBudget || 300000;
      const rev = {
        id: Date.now(),
        revisionNumber: list.length + 1,
        previousAmount: prev,
        revisedAmount: Number(body.revisedAmount || body.newAmount || prev),
        reason: body.reason || 'Scope revision',
        approvedBy: 'Rishi Anand',
        approvedAt: new Date().toISOString(),
      };
      revsMap[projId] = [rev, ...list];
      setStorage('budget_revisions', revsMap);
      if (budgets[projId]) {
        budgets[projId].approvedBudget = rev.revisedAmount;
        setStorage('budgets', budgets);
      }
      return ok(rev, 201);
    }
  }

  const quotationsMatch = urlPath.match(/^\/projects\/(\d+)\/quotations$/);
  if (quotationsMatch) {
    const projId = Number(quotationsMatch[1]);
    const quotes = getStorage<any[]>('quotations', INITIAL_QUOTATIONS);
    if (method === 'get') return ok(quotes.filter((q) => q.projectId === projId));
    if (method === 'post') {
      const body = parseBody(config);
      const vendors = getStorage<MockVendor[]>('vendors', INITIAL_VENDORS);
      const vendor = vendors.find((v) => v.id === Number(body.vendorId));
      const items = (body.items || []).map((it: any, idx: number) => ({
        id: Date.now() + idx,
        description: it.description || 'Line Item',
        quantity: Number(it.quantity || 1),
        unitPrice: Number(it.unitPrice || 0),
        subtotal: Number(it.quantity || 1) * Number(it.unitPrice || 0),
      }));
      const itemsSum = items.reduce((s: number, it: any) => s + it.subtotal, 0);
      const created = {
        id: Date.now(),
        projectId: projId,
        quoteReference: body.quoteReference || `QT-2026-${Math.floor(100 + Math.random() * 899)}`,
        vendorId: Number(body.vendorId || 1),
        vendorName: vendor?.name || 'Vendor',
        issueDate: body.issueDate || new Date().toISOString().split('T')[0],
        validUntil: body.validUntil || addDays(new Date().toISOString().split('T')[0], 30),
        currency: body.currency || 'USD',
        taxAmount: Number(body.taxAmount || 0),
        totalAmount: itemsSum + Number(body.taxAmount || 0),
        status: 'SUBMITTED',
        notes: body.notes || '',
        items,
      };
      quotes.unshift(created);
      setStorage('quotations', quotes);
      return ok(created, 201);
    }
  }

  const quoteStatusMatch = urlPath.match(/^\/quotations\/(\d+)\/status$/);
  if (quoteStatusMatch && method === 'put') {
    const qId = Number(quoteStatusMatch[1]);
    const body = parseBody(config);
    const quotes = getStorage<any[]>('quotations', INITIAL_QUOTATIONS);
    const idx = quotes.findIndex((q) => q.id === qId);
    if (idx !== -1) {
      quotes[idx].status = body.status || 'ACCEPTED';
      setStorage('quotations', quotes);
      return ok(quotes[idx]);
    }
    return ok({ id: qId, status: body.status });
  }

  const poMatch = urlPath.match(/^\/projects\/(\d+)\/purchase-orders$/);
  if (poMatch) {
    const projId = Number(poMatch[1]);
    const pos = getStorage<any[]>('purchase_orders', INITIAL_PURCHASE_ORDERS);
    if (method === 'get') return ok(pos.filter((p) => p.projectId === projId));
    if (method === 'post') {
      const body = parseBody(config);
      const vendors = getStorage<MockVendor[]>('vendors', INITIAL_VENDORS);
      const vendor = vendors.find((v) => v.id === Number(body.vendorId));
      const lines = (body.lines || body.items || []).map((l: any, idx: number) => ({
        id: Date.now() + idx,
        description: l.description || 'Order Line',
        quantity: Number(l.quantity || 1),
        unitPrice: Number(l.unitPrice || 0),
        lineTotal: Number(l.quantity || 1) * Number(l.unitPrice || 0),
        deliveredQuantity: 0,
      }));
      const totalCommittedAmount = lines.reduce((s: number, l: any) => s + l.lineTotal, 0);
      const created = {
        id: Date.now(),
        projectId: projId,
        poReference: body.poReference || `PO-2026-${Math.floor(200 + Math.random() * 799)}`,
        vendorId: Number(body.vendorId || 1),
        vendorName: vendor?.name || 'Vendor',
        quotationId: body.quotationId ? Number(body.quotationId) : undefined,
        orderDate: body.orderDate || new Date().toISOString().split('T')[0],
        expectedDeliveryDate: body.expectedDeliveryDate || addDays(new Date().toISOString().split('T')[0], 14),
        currency: body.currency || 'USD',
        totalCommittedAmount,
        approvalStatus: 'DRAFT',
        deliveryStatus: 'PENDING',
        notes: body.notes || '',
        lines,
      };
      pos.unshift(created);
      setStorage('purchase_orders', pos);
      return ok(created, 201);
    }
  }

  const poStatusMatch = urlPath.match(/^\/purchase-orders\/(\d+)\/status$/);
  if (poStatusMatch && method === 'put') {
    const poId = Number(poStatusMatch[1]);
    const body = parseBody(config);
    const pos = getStorage<any[]>('purchase_orders', INITIAL_PURCHASE_ORDERS);
    const idx = pos.findIndex((p) => p.id === poId);
    if (idx !== -1) {
      pos[idx].approvalStatus = body.status || 'APPROVED';
      setStorage('purchase_orders', pos);
      return ok(pos[idx]);
    }
    return ok({ id: poId, approvalStatus: body.status });
  }

  const poDeliveriesMatch = urlPath.match(/^\/purchase-orders\/(\d+)\/deliveries$/);
  if (poDeliveriesMatch) {
    const poId = Number(poDeliveriesMatch[1]);
    const delMap = getStorage<Record<number, any[]>>('po_deliveries', INITIAL_PO_DELIVERIES);
    const list = delMap[poId] || [];
    if (method === 'get') return ok(list);
    if (method === 'post') {
      const body = parseBody(config);
      const pos = getStorage<any[]>('purchase_orders', INITIAL_PURCHASE_ORDERS);
      const po = pos.find((p) => p.id === poId);
      const line = po?.lines?.find((l: any) => l.id === Number(body.poLineId));
      const created = {
        id: Date.now(),
        deliveryReference: body.deliveryReference || `CHALLAN-${Math.floor(1000 + Math.random() * 8999)}`,
        poLineId: body.poLineId ? Number(body.poLineId) : undefined,
        lineDescription: line?.description || 'Delivery Item',
        actualDeliveryDate: body.actualDeliveryDate || new Date().toISOString().split('T')[0],
        quantityDelivered: Number(body.quantityDelivered || 1),
        receivedBy: 'Rishi Anand',
        status: 'RECEIVED',
        notes: body.notes || '',
      };
      delMap[poId] = [created, ...list];
      setStorage('po_deliveries', delMap);
      if (line) {
        line.deliveredQuantity = Number(line.deliveredQuantity || 0) + created.quantityDelivered;
        po.deliveryStatus = 'PARTIALLY_DELIVERED';
        setStorage('purchase_orders', pos);
      }
      return ok(created, 201);
    }
  }

  const expensesMatch = urlPath.match(/^\/projects\/(\d+)\/expenses$/);
  if (expensesMatch) {
    const projId = Number(expensesMatch[1]);
    const expenses = getStorage<any[]>('expenses', INITIAL_EXPENSES);
    if (method === 'get') return ok(expenses.filter((e) => e.projectId === projId));
    if (method === 'post') {
      const body = parseBody(config);
      const created = {
        id: Date.now(),
        projectId: projId,
        category: body.category || 'OTHER',
        amount: Number(body.amount || 0),
        currency: body.currency || 'USD',
        expenseDate: body.expenseDate || new Date().toISOString().split('T')[0],
        description: body.description || 'Recorded Project Expense',
        taskId: body.taskId ? Number(body.taskId) : undefined,
        vendorId: body.vendorId ? Number(body.vendorId) : undefined,
        purchaseOrderId: body.purchaseOrderId ? Number(body.purchaseOrderId) : undefined,
        recordedBy: 'Rishi Anand',
        recordedAt: new Date().toISOString(),
      };
      expenses.unshift(created);
      setStorage('expenses', expenses);
      return ok(created, 201);
    }
  }

  // 13. Deliverables & Approval Gates
  const projDelivsMatch = urlPath.match(/^\/projects\/(\d+)\/deliverables$/);
  if (projDelivsMatch) {
    const projId = Number(projDelivsMatch[1]);
    const list = getStorage<any[]>('deliverables', INITIAL_DELIVERABLES);
    if (method === 'get') return ok(list.filter((d) => d.projectId === projId));
    if (method === 'post') {
      const body = parseBody(config);
      const projects = getStorage<MockProject[]>('projects', INITIAL_PROJECTS);
      const users = getStorage<any[]>('users', INITIAL_USERS);
      const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
      const proj = projects.find((p) => p.id === projId);
      const respUser = users.find((u) => u.id === Number(body.responsibleUserId));
      const revUser = users.find((u) => u.id === Number(body.assignedReviewerId));
      const linkedTask = tasks.find((t) => t.id === Number(body.taskId));
      const created = {
        id: Date.now(),
        projectId: projId,
        projectName: proj?.name || 'Project',
        taskId: linkedTask?.id,
        taskName: linkedTask?.name,
        name: body.name || 'New Deliverable',
        description: body.description || '',
        deliverableType: body.deliverableType || 'TECHNICAL_DOCUMENTATION',
        responsibleUserId: respUser?.id || 3,
        responsibleUsername: respUser?.username || 'Maya Sharma',
        assignedReviewerId: revUser?.id || 2,
        assignedReviewerUsername: revUser?.username || 'Alex Mercer',
        requiredSubmissionDate: body.requiredSubmissionDate || '2026-12-15',
        requestedDecisionDate: body.requestedDecisionDate || '2026-12-20',
        status: 'PLANNED',
        currentVersionNumber: 0,
        isClientVisible: Boolean(body.isClientVisible),
        isConfidential: Boolean(body.isConfidential),
        isOverdue: false,
        documentsCount: 0,
        approvalsCount: 0,
        createdAt: new Date().toISOString(),
      };
      list.unshift(created);
      setStorage('deliverables', list);
      return ok(created, 201);
    }
  }

  const delivDocsMatch = urlPath.match(/^\/deliverables\/(\d+)\/documents$/);
  if (delivDocsMatch && method === 'post') {
    const delivId = Number(delivDocsMatch[1]);
    const list = getStorage<any[]>('deliverables', INITIAL_DELIVERABLES);
    const docsMap = getStorage<Record<number, any[]>>('deliv_docs', INITIAL_DELIVERABLE_DOCUMENTS);
    const form = parseBody(config);
    let filename = `deliverable_v_upload.pdf`;
    let fileSize = 512000;
    let versionNotes = '';
    if (typeof FormData !== 'undefined' && form instanceof FormData) {
      const f = form.get('file');
      if (f instanceof File) {
        filename = f.name;
        fileSize = f.size || 512000;
      }
      versionNotes = String(form.get('versionNotes') || '');
    }
    const existing = docsMap[delivId] || [];
    const nextVersion = existing.length + 1;
    const newDoc = {
      id: Date.now(),
      deliverableId: delivId,
      versionNumber: nextVersion,
      originalFilename: filename,
      storageKey: `deliverables/${delivId}/v${nextVersion}/${filename}`,
      fileSize,
      contentType: 'application/octet-stream',
      checksum: 'sha256:demo_' + Date.now(),
      versionNotes: versionNotes || `Uploaded version ${nextVersion}`,
      submissionStatus: 'IN_PROGRESS',
      uploadedBy: 'Rishi Anand',
      uploadedAt: new Date().toISOString(),
    };
    docsMap[delivId] = [newDoc, ...existing];
    setStorage('deliv_docs', docsMap);

    const dIdx = list.findIndex((d) => d.id === delivId);
    if (dIdx !== -1) {
      list[dIdx].currentVersionNumber = nextVersion;
      list[dIdx].documentsCount = docsMap[delivId].length;
      if (list[dIdx].status === 'PLANNED') list[dIdx].status = 'IN_PROGRESS';
      setStorage('deliverables', list);
    }
    return ok(newDoc, 201);
  }

  const delivSubmitMatch = urlPath.match(/^\/deliverables\/(\d+)\/submit$/);
  if (delivSubmitMatch && method === 'post') {
    const delivId = Number(delivSubmitMatch[1]);
    const list = getStorage<any[]>('deliverables', INITIAL_DELIVERABLES);
    const idx = list.findIndex((d) => d.id === delivId);
    if (idx !== -1) {
      list[idx].status = 'UNDER_REVIEW';
      list[idx].actualSubmissionDate = new Date().toISOString().split('T')[0];
      setStorage('deliverables', list);
      return ok(list[idx]);
    }
    return ok({ id: delivId, status: 'UNDER_REVIEW' });
  }

  const delivReviewMatch = urlPath.match(/^\/deliverables\/(\d+)\/reviews(?:\/decision)?$/);
  if (delivReviewMatch && method === 'post') {
    const delivId = Number(delivReviewMatch[1]);
    const body = parseBody(config);
    const list = getStorage<any[]>('deliverables', INITIAL_DELIVERABLES);
    const appsMap = getStorage<Record<number, any[]>>('deliv_approvals', INITIAL_DELIVERABLE_APPROVALS);
    const gates = getStorage<any[]>('approval_gates', INITIAL_APPROVAL_GATES);
    const idx = list.findIndex((d) => d.id === delivId);
    const decision = body.decision || 'APPROVED';
    const prevStatus = idx !== -1 ? list[idx].status : 'UNDER_REVIEW';

    if (idx !== -1) {
      list[idx].status = decision;
      list[idx].actualDecisionDate = new Date().toISOString().split('T')[0];
      list[idx].approvalsCount = (list[idx].approvalsCount || 0) + 1;
      setStorage('deliverables', list);
    }
    const approval = {
      id: Date.now(),
      deliverableId: delivId,
      documentVersionNumber: idx !== -1 ? list[idx].currentVersionNumber : 1,
      reviewerId: 1,
      reviewerUsername: 'admin',
      decision,
      decisionDate: new Date().toISOString(),
      comments: body.comments || 'Reviewed in Syncora Demo Workspace',
      previousStatus: prevStatus,
      resultingStatus: decision,
      turnaroundHours: 12.5,
    };
    appsMap[delivId] = [approval, ...(appsMap[delivId] || [])];
    setStorage('deliv_approvals', appsMap);

    gates.forEach((g) => {
      if (g.deliverableId === delivId) {
        g.deliverableStatus = decision;
        g.isSatisfied = decision === 'APPROVED';
      }
    });
    setStorage('approval_gates', gates);
    return ok(approval, 201);
  }

  const delivVersionsMatch = urlPath.match(/^\/deliverables\/(\d+)\/versions$/);
  if (delivVersionsMatch) {
    const delivId = Number(delivVersionsMatch[1]);
    const docsMap = getStorage<Record<number, any[]>>('deliv_docs', INITIAL_DELIVERABLE_DOCUMENTS);
    return ok(docsMap[delivId] || []);
  }

  const delivHistoryMatch = urlPath.match(/^\/deliverables\/(\d+)\/history$/);
  if (delivHistoryMatch) {
    const delivId = Number(delivHistoryMatch[1]);
    const appsMap = getStorage<Record<number, any[]>>('deliv_approvals', INITIAL_DELIVERABLE_APPROVALS);
    return ok(appsMap[delivId] || []);
  }

  const delivDownloadMatch = urlPath.match(/^\/deliverables\/(\d+)\/documents\/(\d+)\/download$/);
  if (delivDownloadMatch) {
    return okBlob('SYNCORA Deliverable Artifact\nGenerated in Live Interactive Demo Workspace\n', 'application/octet-stream');
  }

  const delivDelayMatch = urlPath.match(/^\/deliverables\/(\d+)\/delay-impact$/);
  if (delivDelayMatch) {
    const delivId = Number(delivDelayMatch[1]);
    const list = getStorage<any[]>('deliverables', INITIAL_DELIVERABLES);
    const d = list.find((x) => x.id === delivId) || list[0];
    const gates = getStorage<any[]>('approval_gates', INITIAL_APPROVAL_GATES).filter(
      (g) => g.deliverableId === d.id && !g.isSatisfied
    );
    return ok({
      deliverableId: d.id,
      deliverableName: d.name,
      requestedDecisionDate: d.requestedDecisionDate || '2026-11-26',
      isOverdue: Boolean(d.isOverdue),
      daysOverdue: d.isOverdue ? 3 : 0,
      blockedTasksCount: gates.length,
      blockedTaskNames: gates.map((g) => g.taskName),
      impactsCriticalPath: gates.length > 0,
      potentialScheduleSlipDays: gates.length > 0 ? 3 : 0,
    });
  }

  const taskGatesMatch = urlPath.match(/^\/tasks\/(\d+)\/approval-gates$/);
  if (taskGatesMatch) {
    const taskId = Number(taskGatesMatch[1]);
    const gates = getStorage<any[]>('approval_gates', INITIAL_APPROVAL_GATES);
    if (method === 'get') return ok(gates.filter((g) => g.taskId === taskId));
    if (method === 'post') {
      const body = parseBody(config);
      const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS);
      const deliverables = getStorage<any[]>('deliverables', INITIAL_DELIVERABLES);
      const t = tasks.find((x) => x.id === taskId);
      const del = deliverables.find((x) => x.id === Number(body.deliverableId));
      const newGate = {
        id: Date.now(),
        taskId,
        taskName: t?.name || `Task #${taskId}`,
        deliverableId: Number(body.deliverableId),
        deliverableName: del?.name || `Deliverable #${body.deliverableId}`,
        deliverableStatus: del?.status || 'UNDER_REVIEW',
        gateType: body.gateType || 'COMPLETION_GATE',
        isMandatory: body.isMandatory !== false,
        isSatisfied: del?.status === 'APPROVED',
        createdAt: new Date().toISOString(),
      };
      gates.push(newGate);
      setStorage('approval_gates', gates);
      return ok(newGate, 201);
    }
  }

  const delGateMatch = urlPath.match(/^\/approval-gates\/(\d+)$/);
  if (delGateMatch && method === 'delete') {
    const gateId = Number(delGateMatch[1]);
    const gates = getStorage<any[]>('approval_gates', INITIAL_APPROVAL_GATES);
    setStorage('approval_gates', gates.filter((g) => g.id !== gateId));
    return ok({ message: 'Approval gate removed' });
  }

  // 14. Notifications
  if (urlPath === '/notifications/unread-count') {
    const notifs = getStorage<any[]>('notifications', INITIAL_NOTIFICATIONS);
    return ok({ unreadCount: notifs.filter((n) => !n.isRead).length });
  }

  if (urlPath === '/notifications/read-all' && method === 'patch') {
    const notifs = getStorage<any[]>('notifications', INITIAL_NOTIFICATIONS).map((n) => ({ ...n, isRead: true }));
    setStorage('notifications', notifs);
    return ok({ message: 'All notifications marked read' });
  }

  const readOneMatch = urlPath.match(/^\/notifications\/(\d+)\/read$/);
  if (readOneMatch && method === 'patch') {
    const id = Number(readOneMatch[1]);
    const notifs = getStorage<any[]>('notifications', INITIAL_NOTIFICATIONS);
    const idx = notifs.findIndex((n) => n.id === id);
    if (idx !== -1) {
      notifs[idx].isRead = true;
      setStorage('notifications', notifs);
      return ok(notifs[idx]);
    }
    return ok({ id, isRead: true });
  }

  if (urlPath === '/notifications') {
    let notifs = getStorage<any[]>('notifications', INITIAL_NOTIFICATIONS);
    if (query.get('unreadOnly') === 'true') {
      notifs = notifs.filter((n) => !n.isRead);
    }
    return ok(notifs);
  }

  // 15. Integrations (Calendars, Webhooks, API Keys)
  if (urlPath === '/integrations/calendars') {
    return ok(getStorage<any[]>('calendars', INITIAL_CALENDARS));
  }

  const calConnMatch = urlPath.match(/^\/integrations\/calendars\/([^/]+)\/(connect|disconnect)$/);
  if (calConnMatch && method === 'post') {
    const provider = calConnMatch[1];
    const action = calConnMatch[2];
    const body = parseBody(config);
    const cals = getStorage<any[]>('calendars', INITIAL_CALENDARS);
    const idx = cals.findIndex((c) => c.provider === provider);
    if (idx !== -1) {
      if (action === 'connect') {
        cals[idx] = {
          ...cals[idx],
          status: 'CONNECTED',
          accountEmail: body.accountEmail || 'rishi.anand@nexora.example',
          calendarId: body.calendarId || 'primary',
          lastSyncAt: new Date().toISOString(),
          mappedEventCount: cals[idx].mappedEventCount || 12,
        };
      } else {
        cals[idx] = {
          ...cals[idx],
          status: 'DISCONNECTED',
          accountEmail: null,
          calendarId: null,
        };
      }
      setStorage('calendars', cals);
      return ok(cals[idx]);
    }
    return ok({ provider, status: action === 'connect' ? 'CONNECTED' : 'DISCONNECTED' });
  }

  const calSyncMatch = urlPath.match(/^\/projects\/(\d+)\/calendar\/sync$/);
  if (calSyncMatch && method === 'post') {
    const provider = query.get('provider') || 'GOOGLE_CALENDAR';
    const cals = getStorage<any[]>('calendars', INITIAL_CALENDARS);
    const idx = cals.findIndex((c) => c.provider === provider);
    if (idx !== -1) {
      cals[idx].status = 'SYNCED';
      cals[idx].lastSyncAt = new Date().toISOString();
      cals[idx].mappedEventCount = (cals[idx].mappedEventCount || 12) + 2;
      setStorage('calendars', cals);
      return ok(cals[idx]);
    }
    return ok({ status: 'SYNCED', mappedEventCount: 14 });
  }

  if (urlPath === '/integrations/webhooks') {
    const hooks = getStorage<any[]>('webhooks', INITIAL_WEBHOOKS);
    if (method === 'get') return ok(hooks);
    if (method === 'post') {
      const body = parseBody(config);
      const created = {
        id: Date.now(),
        organizationId: 1,
        name: body.name || 'Custom Webhook',
        destinationUrl: body.destinationUrl || 'https://example.com/webhook',
        secretMasked: 'whsec_••••••••••••92ab',
        isEnabled: body.isEnabled !== false,
        subscribedEvents: body.subscribedEvents || ['PROJECT_DELAYED'],
        createdAt: new Date().toISOString(),
        lastDeliveredAt: null,
        failureCount: 0,
        status: 'ACTIVE',
      };
      hooks.unshift(created);
      setStorage('webhooks', hooks);
      return ok(created, 201);
    }
  }

  const hookDeliveriesMatch = urlPath.match(/^\/integrations\/webhooks\/(\d+)\/deliveries$/);
  if (hookDeliveriesMatch && method === 'get') {
    const subId = Number(hookDeliveriesMatch[1]);
    const delMap = getStorage<Record<number, any[]>>('webhook_deliveries', INITIAL_WEBHOOK_DELIVERIES);
    return ok(delMap[subId] || []);
  }

  const hookRetryMatch = urlPath.match(/^\/integrations\/webhooks\/(\d+)\/deliveries\/(\d+)\/retry$/);
  if (hookRetryMatch && method === 'post') {
    const subId = Number(hookRetryMatch[1]);
    const delId = Number(hookRetryMatch[2]);
    const delMap = getStorage<Record<number, any[]>>('webhook_deliveries', INITIAL_WEBHOOK_DELIVERIES);
    const list = delMap[subId] || [];
    const idx = list.findIndex((d) => d.id === delId);
    if (idx !== -1) {
      list[idx] = {
        ...list[idx],
        status: 'SUCCESS',
        responseStatusCode: 200,
        responseBody: '{"retried":true}',
        attemptCount: list[idx].attemptCount + 1,
        errorMessage: null,
      };
      delMap[subId] = list;
      setStorage('webhook_deliveries', delMap);
      return ok(list[idx]);
    }
    return ok({ status: 'SUCCESS' });
  }

  const hookActionMatch = urlPath.match(/^\/integrations\/webhooks\/(\d+)\/(rotate-secret|test)$/);
  if (hookActionMatch && method === 'post') {
    const id = Number(hookActionMatch[1]);
    const action = hookActionMatch[2];
    const hooks = getStorage<any[]>('webhooks', INITIAL_WEBHOOKS);
    const idx = hooks.findIndex((h) => h.id === id);
    if (action === 'rotate-secret') {
      const secret = `whsec_demo_${Math.random().toString(36).slice(2, 12)}`;
      if (idx !== -1) {
        hooks[idx].secretMasked = `whsec_••••••••••••${secret.slice(-4)}`;
        setStorage('webhooks', hooks);
      }
      return ok({ signingSecret: secret, secret });
    }
    const delMap = getStorage<Record<number, any[]>>('webhook_deliveries', INITIAL_WEBHOOK_DELIVERIES);
    const delivery = {
      id: Date.now(),
      subscriptionId: id,
      eventId: 'evt_test_' + Date.now(),
      eventType: 'WEBHOOK_TEST_PING',
      payload: JSON.stringify({ event: 'WEBHOOK_TEST_PING', timestamp: new Date().toISOString() }, null, 2),
      responseStatusCode: 200,
      responseBody: '{"received":true}',
      durationMs: 95,
      status: 'SUCCESS',
      attemptCount: 1,
      errorMessage: null,
      createdAt: new Date().toISOString(),
    };
    delMap[id] = [delivery, ...(delMap[id] || [])];
    setStorage('webhook_deliveries', delMap);
    return ok(delivery);
  }

  const hookCrudMatch = urlPath.match(/^\/integrations\/webhooks\/(\d+)$/);
  if (hookCrudMatch) {
    const id = Number(hookCrudMatch[1]);
    const hooks = getStorage<any[]>('webhooks', INITIAL_WEBHOOKS);
    if (method === 'put') {
      const body = parseBody(config);
      const idx = hooks.findIndex((h) => h.id === id);
      if (idx !== -1) {
        hooks[idx] = { ...hooks[idx], ...body };
        setStorage('webhooks', hooks);
        return ok(hooks[idx]);
      }
      return ok(body);
    }
    if (method === 'delete') {
      setStorage('webhooks', hooks.filter((h) => h.id !== id));
      return ok({ message: 'Webhook deleted' });
    }
  }

  if (urlPath === '/integrations/api-keys') {
    const keys = getStorage<any[]>('api_keys', INITIAL_API_KEYS);
    if (method === 'get') return ok(keys);
    if (method === 'post') {
      const body = parseBody(config);
      const rawKey = `syn_live_${Math.random().toString(36).slice(2, 14)}_${Date.now().toString(36)}`;
      const created = {
        id: Date.now(),
        name: body.name || 'API Integration Key',
        keyPrefix: rawKey.slice(0, 12),
        scopes: body.scopes || ['READ_PROJECTS'],
        rawKey,
        expiresAt: body.expiresInDays ? addDays(new Date().toISOString().split('T')[0], Number(body.expiresInDays)) : null,
        revokedAt: null,
        lastUsedAt: null,
        createdAt: new Date().toISOString(),
        valid: true,
      };
      keys.unshift({ ...created, rawKey: null });
      setStorage('api_keys', keys);
      return ok(created, 201);
    }
  }

  const apiKeyDelMatch = urlPath.match(/^\/integrations\/api-keys\/(\d+)$/);
  if (apiKeyDelMatch && method === 'delete') {
    const id = Number(apiKeyDelMatch[1]);
    const keys = getStorage<any[]>('api_keys', INITIAL_API_KEYS);
    setStorage('api_keys', keys.filter((k) => k.id !== id));
    return ok({ message: 'API key revoked' });
  }

  // 16. AI Scheduling Assistant
  const aiStatusMatch = urlPath.match(/^\/projects\/(\d+)\/assistant\/status$/);
  if (aiStatusMatch) {
    return ok({
      status: 'AVAILABLE',
      provider: 'Syncora Grounded AI Simulator',
      model: 'gemini-2.5-flash (deterministic-grounded)',
    });
  }

  const aiHistoryMatch = urlPath.match(/^\/projects\/(\d+)\/assistant\/history$/);
  if (aiHistoryMatch) {
    const projId = Number(aiHistoryMatch[1]);
    const historyMap = getStorage<Record<number, any[]>>('ai_history', {});
    if (method === 'delete') {
      historyMap[projId] = [];
      setStorage('ai_history', historyMap);
      return ok({ message: 'Conversation cleared' });
    }
    if (!historyMap[projId]) {
      const proj = getStorage<MockProject[]>('projects', INITIAL_PROJECTS).find((p) => p.id === projId);
      historyMap[projId] = [
        {
          id: 1,
          role: 'assistant',
          content: `Hello! I am your grounded AI Scheduling Assistant for **${proj?.name || 'this project'}**. Ask about Critical Path bottlenecks, worker conflicts, or simulate a What-If delay scenario safely without mutating the schedule.`,
          modelUsed: 'gemini-2.5-flash (grounded)',
          sourceCitations: ['CPM Engine Pass v2', 'Resource Conflict Ledger'],
          createdAt: new Date().toISOString(),
        },
      ];
      setStorage('ai_history', historyMap);
    }
    return ok(historyMap[projId]);
  }

  const aiMsgMatch = urlPath.match(/^\/projects\/(\d+)\/assistant\/messages$/);
  if (aiMsgMatch && method === 'post') {
    const projId = Number(aiMsgMatch[1]);
    const body = parseBody(config);
    const prompt = String(body.message || body.content || '').trim();
    const cpm = computeCpmForProject(projId);
    const delay = buildDelayImpactForProject(projId);
    const historyMap = getStorage<Record<number, any[]>>('ai_history', {});
    const existing = historyMap[projId] || [];

    const userMsg = {
      id: Date.now(),
      role: 'user',
      content: prompt,
      createdAt: new Date().toISOString(),
    };

    const lower = prompt.toLowerCase();
    let reply: string;
    if (lower.includes('critical') || lower.includes('bottleneck')) {
      reply = `For **${cpm.projectName}**, the deterministic critical path spans **${cpm.minimumDurationWorkingDays} working days** (${cpm.criticalTaskNames.join(' -> ')}). Any slippage on these tasks delays the projected completion of **${cpm.earliestProjectedCompletion}**.`;
    } else if (lower.includes('delay') || lower.includes('risk') || lower.includes('slip')) {
      reply = `Current schedule forecast is **${delay.forecastCompletionDate}** vs client deadline **${delay.clientDeadline}** (${delay.deadlineStatus}). Primary risk drivers: ${delay.primaryDelayReasons.join('; ')}.`;
    } else if (lower.includes('conflict') || lower.includes('worker') || lower.includes('recommend')) {
      reply = `Active conflict check flagged **Arjun Patel** overlapping across concurrent tasks. Candidate Plan #1 recommends reassigning **Task #3** to **Elena Rostova**, freeing capacity and saving **2 working days**.`;
    } else {
      reply = `Grounded summary for **${cpm.projectName}**: Critical path contains **${cpm.criticalTaskIds.length}** zero-float tasks, baseline forecast is **${delay.forecastCompletionDate}**, and deadline status is **${delay.deadlineStatus}**. You can also run a What-If Scenario simulation above to test task delays.`;
    }

    const assistantMsg = {
      id: Date.now() + 1,
      role: 'assistant',
      content: reply,
      modelUsed: 'gemini-2.5-flash (grounded)',
      sourceCitations: [
        `CPM Graph (${cpm.tasks.length} tasks)`,
        `Delay Ledger (${delay.reportedDelays.length} entries)`,
      ],
      createdAt: new Date().toISOString(),
    };

    historyMap[projId] = [...existing, userMsg, assistantMsg];
    setStorage('ai_history', historyMap);
    return ok(assistantMsg, 201);
  }

  const aiScenarioMatch = urlPath.match(/^\/projects\/(\d+)\/assistant\/scenarios$/);
  if (aiScenarioMatch && method === 'post') {
    const projId = Number(aiScenarioMatch[1]);
    const body = parseBody(config);
    const delayDays = Number(body.additionalDelayDays || body.delayDays || 3);
    const tasks = getStorage<MockTask[]>('tasks', INITIAL_TASKS).filter((t) => t.projectId === projId);
    const proj = getStorage<MockProject[]>('projects', INITIAL_PROJECTS).find((p) => p.id === projId);
    const targetTask = tasks.find((t) => t.id === Number(body.targetTaskId)) || tasks[Math.min(2, tasks.length - 1)] || tasks[0];
    const originalForecast = proj?.expectedCompletionDate || '2026-12-30';
    const workingDaysDifference = targetTask?.priority === 'CRITICAL' ? delayDays : Math.max(1, delayDays - 1);
    const simulatedForecast = addDays(originalForecast, workingDaysDifference);
    const deadline = proj?.deadline || '2027-02-28';
    const simStatus = simulatedForecast > deadline ? 'MISSED' : workingDaysDifference > 2 ? 'AT_RISK' : 'ON_TRACK';

    return ok({
      scenarioType: body.scenarioType || 'TASK_DELAY',
      targetTaskId: targetTask?.id || 1,
      targetTaskName: targetTask?.name || 'Selected Task',
      originalForecast,
      simulatedForecast,
      workingDaysDifference,
      originalDeadlineStatus: 'ON_TRACK',
      simulatedDeadlineStatus: simStatus,
      clientDeadline: deadline,
      aiExplanation: `Injecting a hypothetical ${delayDays}-day ${String(body.delayReason || 'slippage').toLowerCase()} into **${proj?.name || 'this project'}** shifts the projected completion from ${originalForecast} to ${simulatedForecast} (+${workingDaysDifference} working days net CPM ripple after consuming non-critical float).`,
      recommendedNextStep:
        simStatus === 'MISSED'
          ? 'Run Heuristic Bounded Optimization (Schedule -> Optimization) to test parallelizing downstream tasks or reassigning Arjun Patel.'
          : 'Monitor remaining float on Task #3 and apply peer handoff optimization if slippage exceeds 3 days.',
      affectedTasks: tasks.slice(0, 3).map((t) => ({
        taskId: t.id,
        taskName: t.name,
        originalEnd: t.plannedFinishDate || originalForecast,
        simulatedEnd: addDays(t.plannedFinishDate || originalForecast, workingDaysDifference),
        delayDays: workingDaysDifference,
      })),
    });
  }

  // Fallback
  return ok({ message: 'Request processed cleanly in Syncora Demo Mode' });
}
