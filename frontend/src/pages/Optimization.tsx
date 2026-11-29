import React, { useState, useEffect, useCallback } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api } from '../services/api';
import { OptimizationDashboard } from '../components/OptimizationDashboard';
import { useOrganization } from '../context/OrganizationContext';
import { Sparkles, RefreshCw, Calendar } from 'lucide-react';

interface Project {
  id: number;
  name: string;
}

interface TaskOption {
  id: number;
  name: string;
}

export function Optimization() {
  const [searchParams, setSearchParams] = useSearchParams();
  const initialProjectParam = searchParams.get('projectId');

  const [projects, setProjects] = useState<Project[]>([]);
  const [selectedProjectId, setSelectedProjectId] = useState<number | null>(
    initialProjectParam ? Number(initialProjectParam) : null
  );
  const [tasks, setTasks] = useState<TaskOption[]>([]);
  const [loading, setLoading] = useState(true);
  const { currentOrg } = useOrganization();

  useEffect(() => {
    let isMounted = true;
    setLoading(true);
    api.get('/projects')
      .then((res) => {
        if (!isMounted) return;
        const list: Project[] = res.data || [];
        setProjects(list);
        if (list.length > 0) {
          const requestedId = initialProjectParam ? Number(initialProjectParam) : null;
          const valid = requestedId && list.some((p) => p.id === requestedId);
          setSelectedProjectId(valid ? requestedId : list[0].id);
        } else {
          setSelectedProjectId(null);
        }
      })
      .catch((err) => {
        if (!isMounted) return;
        console.error('Failed to load projects for Optimization:', err);
      })
      .finally(() => {
        if (isMounted) setLoading(false);
      });

    return () => {
      isMounted = false;
    };
  }, [currentOrg?.id]);

  const loadProjectTasks = useCallback(async (projectId: number) => {
    try {
      const res = await api.get(`/tasks?projectId=${projectId}`);
      const list = Array.isArray(res.data) ? res.data : [];
      setTasks(list.map((t: any) => ({ id: t.id, name: t.name })));
    } catch (err) {
      console.error('Failed to load tasks for Optimization:', err);
      setTasks([]);
    }
  }, []);

  useEffect(() => {
    if (selectedProjectId) {
      loadProjectTasks(selectedProjectId);
    } else {
      setTasks([]);
    }
  }, [selectedProjectId, loadProjectTasks]);

  const handleProjectChange = (projectId: number) => {
    setSelectedProjectId(projectId);
    setSearchParams({ projectId: String(projectId) }, { replace: true });
  };

  const selectedProject = projects.find((p) => p.id === selectedProjectId);

  return (
    <div className="space-y-6 animate-fadeIn pb-12">
      {/* Page Header */}
      <div className="bg-white p-4 sm:p-6 rounded-2xl shadow-sm border border-gray-200 flex flex-wrap items-center justify-between gap-4">
        <div className="space-y-1">
          <div className="flex flex-wrap items-center gap-2.5">
            <div className="p-2 bg-indigo-100 text-indigo-700 rounded-xl">
              <Sparkles className="w-5 h-5" />
            </div>
            <h1 className="text-xl sm:text-2xl font-black text-gray-900 tracking-tight">Optimization</h1>
            {selectedProject && (
              <span className="text-xs font-semibold px-2.5 py-0.5 rounded-full bg-indigo-50 text-indigo-700 border border-indigo-200 max-w-full truncate">
                {selectedProject.name}
              </span>
            )}
          </div>
          <p className="text-xs text-gray-500">
            Deterministic candidate generation, constraint validation, multi-objective schedule ranking, and conflict resolution.
          </p>
        </div>

        {/* Project Selector & Schedule Link */}
        <div className="flex flex-wrap items-center gap-3">
          <div className="flex items-center gap-2 bg-gray-50 border border-gray-200 rounded-xl px-3 py-1.5 shadow-2xs">
            <label htmlFor="opt-project-select" className="text-[11px] font-bold text-gray-500 uppercase">
              Project:
            </label>
            <select
              id="opt-project-select"
              className="bg-transparent font-bold text-xs text-gray-800 focus:outline-none cursor-pointer max-w-[180px] sm:max-w-[220px] truncate"
              value={selectedProjectId || ''}
              onChange={(e) => handleProjectChange(Number(e.target.value))}
            >
              {projects.length === 0 ? (
                <option value="">No projects available</option>
              ) : (
                projects.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.name}
                  </option>
                ))
              )}
            </select>
          </div>

          <Link
            to="/schedule"
            className="flex items-center gap-1.5 px-3 py-2 bg-white border border-gray-300 hover:bg-gray-50 text-gray-700 rounded-xl text-xs font-semibold shadow-2xs transition"
            title="Open Gantt and Critical Path Schedule"
          >
            <Calendar className="w-3.5 h-3.5 text-gray-500" />
            <span>Schedule View</span>
          </Link>
        </div>
      </div>

      {/* Loading & Empty States */}
      {loading && (
        <div className="bg-white rounded-2xl border border-gray-200 p-12 text-center text-gray-500 text-xs">
          <RefreshCw className="w-5 h-5 mx-auto mb-2 animate-spin text-indigo-600" />
          Loading optimization workspace...
        </div>
      )}

      {!loading && projects.length === 0 && (
        <div className="bg-white rounded-2xl border border-gray-200 p-12 text-center space-y-3">
          <Sparkles className="w-10 h-10 text-gray-300 mx-auto" />
          <h3 className="text-sm font-bold text-gray-900">No Projects Found</h3>
          <p className="text-xs text-gray-500 max-w-sm mx-auto">
            Create a project to generate heuristic schedule optimization runs and recommendations.
          </p>
          <Link
            to="/projects"
            className="inline-flex items-center px-4 py-2 bg-indigo-600 hover:bg-indigo-700 text-white rounded-xl text-xs font-semibold shadow-xs"
          >
            Create Project
          </Link>
        </div>
      )}

      {/* Main Optimization Dashboard */}
      {!loading && selectedProjectId && selectedProject && (
        <OptimizationDashboard
          projectId={selectedProjectId}
          tasks={tasks}
          onScheduleUpdated={() => loadProjectTasks(selectedProjectId)}
        />
      )}
    </div>
  );
}
