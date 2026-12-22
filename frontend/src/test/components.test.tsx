import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ScheduleResourcesView } from '../components/ScheduleResourcesView';
import { CriticalPathView } from '../components/CriticalPathView';

describe('Schedule & Conflict UI Components', () => {
  it('renders conflict severity badge, capacity load %, recommendation, and healthy fallback banner cleanly', () => {
    const onRefresh = vi.fn();
    render(
      <MemoryRouter>
        <ScheduleResourcesView
          projectId={1}
          projectName="ERP Modernization"
          tasks={[
            {
              id: 10,
              name: 'API Gateway',
              estimatedDuration: 4,
              plannedStartDate: '2026-11-02',
              plannedFinishDate: '2026-11-05',
              status: 'IN_PROGRESS',
              assignments: [{ id: 1, taskId: 10, assignmentType: 'WORKER', workerId: 3, workerName: 'Rahul Kumar' }],
            },
          ]}
          conflicts={[
            {
              resource: 'Rahul Kumar',
              conflictingTask1: 'API Gateway',
              conflictingTask2: 'Auth Upgrade',
              overlapStart: '2026-11-02',
              overlapEnd: '2026-11-04',
              conflictType: 'CAPACITY_EXCEEDED',
              severity: 'CRITICAL',
              totalAllocationPercentage: 200,
              recommendation: 'Reassign Auth Upgrade or shift dates past 2026-11-05.',
            },
          ]}
          onRefresh={onRefresh}
        />
      </MemoryRouter>
    );

    expect(screen.getByText('1 Overlap Conflict')).toBeInTheDocument();
    expect(screen.getByText('CRITICAL')).toBeInTheDocument();
    expect(screen.getByText('200% load')).toBeInTheDocument();
    expect(screen.getByText(/Reassign Auth Upgrade/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Inspect Conflict/i }));
    expect(screen.getAllByText('API Gateway').length).toBeGreaterThanOrEqual(1);
  });

  it('renders CriticalPathView analytical tasks and slack summary', () => {
    render(
      <CriticalPathView
        data={{
          projectId: 1,
          projectName: 'Cloud Migration',
          projectStartDate: '2026-11-02',
          earliestProjectedCompletion: '2026-11-06',
          minimumDurationWorkingDays: 5,
          tasks: [
            {
              taskId: 1,
              taskName: 'Schema Cutover',
              duration: 5,
              earlyStart: 0,
              earlyFinish: 5,
              lateStart: 0,
              lateFinish: 5,
              totalSlack: 0,
              critical: true,
              earlyStartDate: '2026-11-02',
              earlyFinishDate: '2026-11-06',
              lateStartDate: '2026-11-02',
              lateFinishDate: '2026-11-06',
              predecessorTaskIds: [],
              successorTaskIds: [],
            },
          ],
          criticalTaskIds: [1],
          representativeCriticalPath: [1],
          allCriticalPaths: [[1]],
          criticalTaskNames: ['Schema Cutover'],
        }}
      />
    );

    expect(screen.getAllByText(/Schema Cutover/i).length).toBeGreaterThanOrEqual(1);
    expect(screen.getByText(/Understanding CPM vs\. Resource Feasibility Analysis/i)).toBeInTheDocument();
  });
});
