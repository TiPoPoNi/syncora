import React, { useState, useMemo, useRef, useEffect } from 'react';
import {
  Calendar, AlertTriangle, ZoomIn, ZoomOut, X, ChevronLeft, ChevronRight, Minus, Plus, Lock
} from 'lucide-react';
import { Link } from 'react-router-dom';

export interface GanttTask {
  id: number;
  name: string;
  startDate: string;
  finishDate: string;
  duration: number;
  progress: number;
  status: string;
  critical: boolean;
  delayed: boolean;
  delayDays: number;
  totalSlack: number;
  dependencies: number[];
  assignees: string[];
}

export interface GanttChartData {
  projectId: number;
  projectName: string;
  projectStartDate: string;
  projectDeadline: string;
  expectedCompletionDate: string;
  deadlineStatus: string;
  currentDate: string;
  tasks: GanttTask[];
}

interface GanttChartProps {
  data: GanttChartData;
  canEdit?: boolean;
  conflictedTaskIds?: number[];
  onUpdateTaskSchedule?: (taskId: number, updates: { plannedStartDate: string; estimatedDuration: number }) => Promise<void>;
}

const ROW_HEIGHT = 48;

function addCalendarDays(dateStr: string, deltaDays: number): string {
  const base = new Date(`${dateStr}T00:00:00`);
  if (Number.isNaN(base.getTime())) return dateStr;
  base.setDate(base.getDate() + deltaDays);
  const year = base.getFullYear();
  const month = String(base.getMonth() + 1).padStart(2, '0');
  const day = String(base.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function GanttChart({
  data,
  canEdit = false,
  conflictedTaskIds = [],
  onUpdateTaskSchedule,
}: GanttChartProps) {
  const [selectedTask, setSelectedTask] = useState<GanttTask | null>(null);
  const [cellWidth, setCellWidth] = useState(38);
  const [savingTaskId, setSavingTaskId] = useState<number | null>(null);
  const [dragState, setDragState] = useState<{
    taskId: number;
    mode: 'move' | 'resize';
    startX: number;
    deltaDays: number;
    task: GanttTask;
  } | null>(null);

  const conflictSet = useMemo(() => new Set(conflictedTaskIds), [conflictedTaskIds]);
  const onUpdateRef = useRef(onUpdateTaskSchedule);
  onUpdateRef.current = onUpdateTaskSchedule;

  useEffect(() => {
    if (selectedTask) {
      const updated = data.tasks.find((t) => t.id === selectedTask.id);
      setSelectedTask(updated || null);
    }
  }, [data.tasks]);

  const { startDate, daysCount, dateList } = useMemo(() => {
    if (!data.tasks || data.tasks.length === 0) {
      const today = new Date();
      return { startDate: today, daysCount: 1, dateList: [today] };
    }

    let minDate = new Date(data.projectStartDate || data.tasks[0].startDate);
    let maxDate = new Date(data.expectedCompletionDate || data.tasks[0].finishDate);

    if (data.projectDeadline) {
      const deadline = new Date(data.projectDeadline);
      if (deadline > maxDate) maxDate = deadline;
    }

    data.tasks.forEach((t) => {
      const s = new Date(t.startDate);
      const f = new Date(t.finishDate);
      if (!isNaN(s.getTime()) && s < minDate) minDate = s;
      if (!isNaN(f.getTime()) && f > maxDate) maxDate = f;
    });

    const start = new Date(minDate);
    start.setDate(start.getDate() - 2);

    const end = new Date(maxDate);
    end.setDate(end.getDate() + 5);

    const dates: Date[] = [];
    const curr = new Date(start);
    while (curr <= end) {
      dates.push(new Date(curr));
      curr.setDate(curr.getDate() + 1);
    }

    return {
      startDate: start,
      daysCount: Math.max(1, dates.length),
      dateList: dates,
    };
  }, [data]);

  const getDayOffset = (dateStr: string) => {
    if (!dateStr) return 0;
    const d = new Date(dateStr);
    if (isNaN(d.getTime())) return 0;
    const diff = Math.floor((d.getTime() - startDate.getTime()) / (1000 * 60 * 60 * 24));
    return Math.max(0, diff);
  };

  useEffect(() => {
    if (!dragState) return;
    const handleMove = (e: PointerEvent) => {
      const pxDelta = e.clientX - dragState.startX;
      const dayDelta = Math.round(pxDelta / cellWidth);
      setDragState((prev) => (prev ? { ...prev, deltaDays: dayDelta } : null));
    };

    const handleUp = async () => {
      const activeDrag = dragState;
      setDragState(null);
      if (!activeDrag || activeDrag.deltaDays === 0 || !onUpdateRef.current) return;

      const task = activeDrag.task;
      const baseDur = Math.max(1, task.duration || 1);
      const nextStart =
        activeDrag.mode === 'move' ? addCalendarDays(task.startDate, activeDrag.deltaDays) : task.startDate;
      const nextDur =
        activeDrag.mode === 'resize' ? Math.max(1, baseDur + activeDrag.deltaDays) : baseDur;

      try {
        setSavingTaskId(task.id);
        await onUpdateRef.current(task.id, {
          plannedStartDate: nextStart,
          estimatedDuration: nextDur,
        });
      } finally {
        setSavingTaskId(null);
      }
    };

    window.addEventListener('pointermove', handleMove);
    window.addEventListener('pointerup', handleUp);
    return () => {
      window.removeEventListener('pointermove', handleMove);
      window.removeEventListener('pointerup', handleUp);
    };
  }, [dragState, cellWidth]);

  const handleKeyboardAdjust = async (task: GanttTask, shiftDays: number, durationDelta: number) => {
    if (!canEdit || !onUpdateTaskSchedule || task.status === 'COMPLETED') return;
    const nextStart = shiftDays !== 0 ? addCalendarDays(task.startDate, shiftDays) : task.startDate;
    const nextDur = Math.max(1, (task.duration || 1) + durationDelta);
    try {
      setSavingTaskId(task.id);
      await onUpdateTaskSchedule(task.id, {
        plannedStartDate: nextStart,
        estimatedDuration: nextDur,
      });
    } finally {
      setSavingTaskId(null);
    }
  };

  const todayOffset = data.currentDate ? getDayOffset(data.currentDate) : -1;
  const deadlineOffset = data.projectDeadline ? getDayOffset(data.projectDeadline) : -1;

  const formatDateHeader = (d: Date) => {
    const day = d.getDate();
    const month = d.toLocaleDateString('en-US', { month: 'short' });
    const isWeekend = d.getDay() === 0 || d.getDay() === 6;
    return { day, month, isWeekend };
  };

  const taskRowIndexMap = useMemo(() => {
    const map = new Map<number, number>();
    data.tasks.forEach((t, idx) => map.set(t.id, idx));
    return map;
  }, [data.tasks]);

  const taskGeometryMap = useMemo(() => {
    const map = new Map<number, { left: number; width: number }>();
    data.tasks.forEach((task) => {
      const startOffset = getDayOffset(task.startDate);
      const endOffset = getDayOffset(task.finishDate);
      const width = Math.max(cellWidth, (endOffset - startOffset + 1) * cellWidth - 4);
      const left = startOffset * cellWidth + 2;
      map.set(task.id, { left, width });
    });
    return map;
  }, [data.tasks, cellWidth, startDate]);

  if (!data.tasks || data.tasks.length === 0) {
    return (
      <div className="bg-white rounded-xl shadow-sm border border-gray-200 p-12 text-center space-y-4">
        <div className="w-12 h-12 bg-blue-50 text-blue-600 rounded-full flex items-center justify-center mx-auto">
          <Calendar className="w-6 h-6" />
        </div>
        <div>
          <h3 className="text-base font-bold text-gray-900">No Tasks in Schedule</h3>
          <p className="text-xs text-gray-500 max-w-md mx-auto mt-1">
            This project does not have any scheduled tasks yet. Create and sequence tasks to generate the CPM schedule and interactive Gantt timeline.
          </p>
        </div>
        <Link
          to="/tasks"
          className="inline-flex items-center px-4 py-2 bg-blue-600 hover:bg-blue-700 text-white rounded-xl text-xs font-semibold shadow-xs transition"
        >
          Go to Task Planning
        </Link>
      </div>
    );
  }

  return (
    <div className="bg-white rounded-xl shadow-sm border border-gray-200 overflow-hidden flex flex-col">
      {/* Top Gantt Toolbar */}
      <div className="p-3.5 bg-gray-50/80 border-b border-gray-200 flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2.5 text-xs text-gray-600">
          <span className="font-bold text-[10px] text-gray-400 uppercase tracking-wider">Legend:</span>

          <span className="flex items-center gap-1.5 bg-white px-2 py-1 rounded-md border border-gray-200 shadow-2xs">
            <span className="w-3 h-3 rounded-xs bg-rose-600 inline-flex items-center justify-center text-[7px] font-black text-white">C</span>
            <span className="font-semibold text-gray-800 text-[11px]">Critical Path (CPM)</span>
          </span>

          <span className="flex items-center gap-1.5 bg-white px-2 py-1 rounded-md border border-gray-200 shadow-2xs">
            <span className="w-3 h-3 rounded-xs bg-blue-600 inline-block" />
            <span className="font-semibold text-gray-800 text-[11px]">Normal</span>
          </span>

          <span className="flex items-center gap-1.5 bg-white px-2 py-1 rounded-md border border-gray-200 shadow-2xs">
            <span className="w-2.5 h-2.5 rotate-45 bg-purple-600 inline-block" />
            <span className="font-semibold text-gray-800 text-[11px]">Milestone</span>
          </span>

          <span className="flex items-center gap-1.5 bg-white px-2 py-1 rounded-md border border-gray-200 shadow-2xs">
            <span className="w-3 h-3 rounded-xs bg-amber-500 inline-flex items-center justify-center text-[7px] font-black text-white">!</span>
            <span className="font-semibold text-gray-800 text-[11px]">Delayed / Conflict</span>
          </span>

          <span className="flex items-center gap-1.5 bg-white px-2 py-1 rounded-md border border-gray-200 shadow-2xs">
            <span className="w-3 h-3 rounded-xs bg-emerald-600 inline-flex items-center justify-center text-[7px] font-black text-white">✓</span>
            <span className="font-semibold text-gray-800 text-[11px]">Completed</span>
          </span>
        </div>

        <div className="flex items-center gap-2 flex-wrap">
          {canEdit ? (
            <span className="text-[11px] font-medium text-blue-700 bg-blue-50 border border-blue-200 px-2.5 py-1 rounded-lg">
              Drag bar to shift • Drag edge to resize
            </span>
          ) : (
            <span className="inline-flex items-center gap-1 text-[11px] font-medium text-gray-500 bg-gray-100 px-2.5 py-1 rounded-lg">
              <Lock className="w-3 h-3" /> Read-only view
            </span>
          )}

          <div className="flex items-center bg-white border border-gray-200 rounded-lg p-0.5 shadow-2xs text-[11px]">
            <button
              type="button"
              onClick={() => setCellWidth(26)}
              className={`px-2 py-1 rounded font-medium transition ${
                cellWidth === 26 ? 'bg-gray-100 font-bold text-blue-700' : 'text-gray-600 hover:text-gray-900'
              }`}
            >
              Compact
            </button>
            <button
              type="button"
              onClick={() => setCellWidth(38)}
              className={`px-2 py-1 rounded font-medium transition ${
                cellWidth === 38 ? 'bg-gray-100 font-bold text-blue-700' : 'text-gray-600 hover:text-gray-900'
              }`}
            >
              Day
            </button>
            <button
              type="button"
              onClick={() => setCellWidth(52)}
              className={`px-2 py-1 rounded font-medium transition ${
                cellWidth === 52 ? 'bg-gray-100 font-bold text-blue-700' : 'text-gray-600 hover:text-gray-900'
              }`}
            >
              Wide
            </button>
          </div>

          <div className="flex items-center space-x-1 bg-white border border-gray-200 rounded-lg p-1 shadow-2xs">
            <button
              type="button"
              onClick={() => setCellWidth((prev) => Math.max(20, prev - 4))}
              className="p-1 hover:bg-gray-100 rounded text-gray-600 transition"
              title="Zoom Out"
              aria-label="Zoom Out"
            >
              <ZoomOut className="w-3.5 h-3.5" />
            </button>
            <span className="text-[11px] font-semibold text-gray-500 px-1">{cellWidth}px</span>
            <button
              type="button"
              onClick={() => setCellWidth((prev) => Math.min(68, prev + 4))}
              className="p-1 hover:bg-gray-100 rounded text-gray-600 transition"
              title="Zoom In"
              aria-label="Zoom In"
            >
              <ZoomIn className="w-3.5 h-3.5" />
            </button>
          </div>
        </div>
      </div>

      {/* Gantt Matrix Grid */}
      <div className="flex-1 overflow-x-auto overflow-y-auto max-h-[600px] relative">
        <div className="min-w-fit flex">
          {/* Left Sticky Task Column */}
          <div className="w-44 sm:w-64 lg:w-80 flex-shrink-0 bg-white border-r border-gray-200 sticky left-0 z-20 shadow-sm">
            <div className="h-12 border-b border-gray-200 bg-gray-100 px-4 flex items-center justify-between font-bold text-xs uppercase tracking-wider text-gray-700 sticky top-0 z-30">
              <span>Task & Schedule</span>
              <span className="text-[10px] text-gray-400 font-normal">Float</span>
            </div>

            {data.tasks.map((task) => {
              const isSelected = selectedTask?.id === task.id;
              const hasConflict = conflictSet.has(task.id);
              return (
                <button
                  type="button"
                  key={task.id}
                  onClick={() => setSelectedTask(task)}
                  className={`w-full text-left h-12 border-b border-gray-100 px-4 flex items-center justify-between cursor-pointer transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-blue-500 ${
                    isSelected ? 'bg-blue-50/90 border-l-4 border-l-blue-600' : 'hover:bg-gray-50'
                  }`}
                >
                  <div className="truncate pr-2">
                    <div className="text-xs font-semibold text-gray-800 truncate flex items-center gap-1.5">
                      {task.critical && (
                        <span className="px-1 py-0.2 rounded text-[9px] font-black bg-rose-600 text-white flex-shrink-0">
                          CPM
                        </span>
                      )}
                      {hasConflict && (
                        <span title="Resource overlap conflict" className="inline-flex flex-shrink-0">
                          <AlertTriangle className="w-3.5 h-3.5 text-amber-600" />
                        </span>
                      )}
                      <span className="truncate">{task.name}</span>
                    </div>
                    <div className="text-[10px] text-gray-400 mt-0.5">
                      {task.duration === 0 ? 'Milestone' : `${task.duration}d`} • {task.startDate}
                    </div>
                  </div>

                  <div className="flex items-center space-x-1 flex-shrink-0">
                    <span
                      className={`px-1.5 py-0.5 rounded text-[10px] font-bold ${
                        task.critical ? 'bg-rose-100 text-rose-800' : 'bg-emerald-100 text-emerald-800'
                      }`}
                    >
                      {task.totalSlack}d
                    </span>
                    {task.delayed && (
                      <span className="px-1.5 py-0.5 rounded text-[10px] font-bold bg-amber-100 text-amber-800">
                        +{task.delayDays}d
                      </span>
                    )}
                  </div>
                </button>
              );
            })}
          </div>

          {/* Timeline Canvas */}
          <div className="relative flex-1">
            {/* Day Header */}
            <div className="h-12 border-b border-gray-200 bg-gray-100 flex sticky top-0 z-10">
              {dateList.map((d, idx) => {
                const { day, month, isWeekend } = formatDateHeader(d);
                return (
                  <div
                    key={idx}
                    style={{ width: `${cellWidth}px` }}
                    className={`flex-shrink-0 border-r border-gray-200 flex flex-col items-center justify-center text-[10px] ${
                      isWeekend ? 'bg-gray-200/50 font-semibold text-gray-400' : 'text-gray-600'
                    }`}
                  >
                    <span className="font-bold">{day}</span>
                    <span className="text-[9px] uppercase tracking-tighter">{month}</span>
                  </div>
                );
              })}
            </div>

            <div className="relative">
              {/* Vertical Day Grid */}
              <div className="absolute inset-0 flex pointer-events-none">
                {dateList.map((d, idx) => {
                  const isWeekend = d.getDay() === 0 || d.getDay() === 6;
                  return (
                    <div
                      key={idx}
                      style={{ width: `${cellWidth}px` }}
                      className={`flex-shrink-0 border-r border-gray-100 h-full ${isWeekend ? 'bg-gray-50/50' : ''}`}
                    />
                  );
                })}
              </div>

              {/* SVG Dependency Arrows Layer */}
              <svg
                className="absolute inset-0 pointer-events-none z-0"
                width={daysCount * cellWidth}
                height={data.tasks.length * ROW_HEIGHT}
                aria-hidden="true"
              >
                <defs>
                  <marker id="gantt-arrow" markerWidth="6" markerHeight="6" refX="5" refY="3" orient="auto">
                    <path d="M0,0 L6,3 L0,6 Z" fill="#64748b" />
                  </marker>
                  <marker id="gantt-arrow-critical" markerWidth="6" markerHeight="6" refX="5" refY="3" orient="auto">
                    <path d="M0,0 L6,3 L0,6 Z" fill="#e11d48" />
                  </marker>
                </defs>
                {data.tasks.map((task) => {
                  const succIdx = taskRowIndexMap.get(task.id);
                  const succGeo = taskGeometryMap.get(task.id);
                  if (succIdx === undefined || !succGeo) return null;
                  return (task.dependencies || []).map((predId) => {
                    const predIdx = taskRowIndexMap.get(predId);
                    const predGeo = taskGeometryMap.get(predId);
                    if (predIdx === undefined || !predGeo) return null;

                    const predTask = data.tasks[predIdx];
                    const isCriticalEdge = Boolean(predTask?.critical && task.critical);
                    const x1 = predGeo.left + predGeo.width;
                    const y1 = predIdx * ROW_HEIGHT + ROW_HEIGHT / 2;
                    const x2 = succGeo.left;
                    const y2 = succIdx * ROW_HEIGHT + ROW_HEIGHT / 2;
                    const midX = Math.max(x1 + 10, (x1 + x2) / 2);
                    const dPath =
                      x2 >= x1
                        ? `M ${x1} ${y1} L ${midX} ${y1} L ${midX} ${y2} L ${x2} ${y2}`
                        : `M ${x1} ${y1} L ${x1 + 8} ${y1} L ${x1 + 8} ${y2} L ${x2} ${y2}`;

                    return (
                      <path
                        key={`${predId}-${task.id}`}
                        d={dPath}
                        fill="none"
                        stroke={isCriticalEdge ? '#e11d48' : '#94a3b8'}
                        strokeWidth={isCriticalEdge ? 1.8 : 1.3}
                        markerEnd={isCriticalEdge ? 'url(#gantt-arrow-critical)' : 'url(#gantt-arrow)'}
                      />
                    );
                  });
                })}
              </svg>

              {/* Today Marker */}
              {todayOffset >= 0 && todayOffset < daysCount && (
                <div
                  style={{ left: `${todayOffset * cellWidth + cellWidth / 2}px` }}
                  className="absolute top-0 bottom-0 w-0.5 bg-blue-500 z-10 pointer-events-none shadow-sm"
                >
                  <span className="absolute -top-3.5 -translate-x-1/2 bg-blue-600 text-white text-[9px] font-bold px-1.5 py-0.5 rounded shadow">
                    Today
                  </span>
                </div>
              )}

              {/* Deadline Marker */}
              {deadlineOffset >= 0 && deadlineOffset < daysCount && (
                <div
                  style={{ left: `${deadlineOffset * cellWidth + cellWidth / 2}px` }}
                  className="absolute top-0 bottom-0 w-0.5 border-l-2 border-dashed border-rose-600 z-10 pointer-events-none shadow"
                >
                  <span className="absolute -top-3.5 -translate-x-1/2 bg-rose-600 text-white text-[9px] font-bold px-1.5 py-0.5 rounded shadow">
                    Deadline
                  </span>
                </div>
              )}

              {/* Task Bars */}
              {data.tasks.map((task) => {
                const baseGeo = taskGeometryMap.get(task.id) || { left: 2, width: cellWidth };
                const activeDrag = dragState?.taskId === task.id ? dragState : null;
                const leftOffset =
                  activeDrag?.mode === 'move' ? activeDrag.deltaDays * cellWidth : 0;
                const widthDelta =
                  activeDrag?.mode === 'resize' ? activeDrag.deltaDays * cellWidth : 0;

                const leftPos = Math.max(0, baseGeo.left + leftOffset);
                const barWidth = Math.max(cellWidth, baseGeo.width + widthDelta);
                const isSelected = selectedTask?.id === task.id;
                const hasConflict = conflictSet.has(task.id);
                const isEditable = canEdit && task.status !== 'COMPLETED' && Boolean(onUpdateTaskSchedule);

                let barBg = 'bg-blue-600 border-blue-700';
                if (task.status === 'COMPLETED') {
                  barBg = 'bg-emerald-600 border-emerald-700';
                } else if (task.critical) {
                  barBg = 'bg-rose-600 border-rose-700 ring-1 ring-rose-300';
                } else if (task.delayed) {
                  barBg = 'bg-amber-500 border-amber-600';
                }

                return (
                  <div
                    key={task.id}
                    className="h-12 border-b border-gray-100 relative flex items-center"
                    style={{ width: `${daysCount * cellWidth}px` }}
                  >
                    {task.duration === 0 ? (
                      <button
                        type="button"
                        onClick={() => setSelectedTask(task)}
                        style={{ left: `${leftPos + cellWidth / 2 - 10}px` }}
                        className={`absolute w-5 h-5 rotate-45 bg-purple-600 border-2 border-white shadow-md cursor-pointer focus:outline-none focus:ring-2 focus:ring-blue-500 ${
                          isSelected ? 'ring-2 ring-blue-500 scale-110' : ''
                        }`}
                        title={`Milestone: ${task.name} (${task.startDate})`}
                        aria-label={`Milestone ${task.name}`}
                      />
                    ) : (
                      <div
                        role="button"
                        tabIndex={0}
                        onClick={() => setSelectedTask(task)}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter' || e.key === ' ') {
                            e.preventDefault();
                            setSelectedTask(task);
                          }
                        }}
                        onPointerDown={(e) => {
                          if (!isEditable) return;
                          e.stopPropagation();
                          setDragState({
                            taskId: task.id,
                            mode: 'move',
                            startX: e.clientX,
                            deltaDays: 0,
                            task,
                          });
                        }}
                        style={{ left: `${leftPos}px`, width: `${barWidth}px` }}
                        className={`absolute h-7 rounded-md text-white shadow-xs flex items-center px-2 border select-none transition-shadow ${barBg} ${
                          isEditable ? 'cursor-grab active:cursor-grabbing' : 'cursor-pointer'
                        } ${isSelected ? 'ring-2 ring-offset-1 ring-blue-500 z-10' : ''} ${
                          savingTaskId === task.id ? 'opacity-70' : ''
                        }`}
                        title={`${task.name} (${task.duration}d) [${task.startDate} to ${task.finishDate}] - Float: ${task.totalSlack}d`}
                      >
                        {task.progress > 0 && (
                          <div
                            style={{ width: `${task.progress}%` }}
                            className="absolute left-0 top-0 bottom-0 bg-white/20 rounded-l-md pointer-events-none"
                          />
                        )}

                        <div className="relative z-10 text-[11px] font-bold truncate flex items-center gap-1.5 drop-shadow-xs pointer-events-none">
                          {task.critical && (
                            <span className="px-1 py-0.2 rounded text-[8px] font-black bg-white/25 text-white flex-shrink-0">
                              CPM
                            </span>
                          )}
                          {hasConflict && (
                            <span className="px-1 py-0.2 rounded text-[8px] font-black bg-amber-300 text-amber-950 flex-shrink-0">
                              !
                            </span>
                          )}
                          <span className="truncate">{task.name}</span>
                          {activeDrag && activeDrag.deltaDays !== 0 && (
                            <span className="ml-1 px-1 rounded bg-slate-900/70 text-[9px]">
                              {activeDrag.deltaDays > 0 ? `+${activeDrag.deltaDays}d` : `${activeDrag.deltaDays}d`}
                            </span>
                          )}
                        </div>

                        {isEditable && (
                          <div
                            role="separator"
                            aria-orientation="vertical"
                            aria-label={`Resize duration for ${task.name}`}
                            onPointerDown={(e) => {
                              e.stopPropagation();
                              setDragState({
                                taskId: task.id,
                                mode: 'resize',
                                startX: e.clientX,
                                deltaDays: 0,
                                task,
                              });
                            }}
                            className="absolute right-0 top-0 bottom-0 w-2 cursor-ew-resize hover:bg-white/40 rounded-r-md"
                          />
                        )}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      </div>

      {/* Selected Task Inspector & Keyboard-Accessible Adjustment Bar */}
      {selectedTask && (
        <div className="p-4 bg-gray-50 border-t border-gray-200 flex flex-wrap items-center justify-between gap-4 text-xs animate-fadeIn">
          <div className="flex flex-wrap items-center gap-3">
            <div
              className={`w-3 h-3 rounded-full flex-shrink-0 ${
                selectedTask.critical ? 'bg-rose-600 ring-4 ring-rose-100' : 'bg-blue-500'
              }`}
            />
            <div>
              <span className="font-bold text-gray-900 text-sm">{selectedTask.name}</span>
              <span className="text-gray-500 ml-2">
                [{selectedTask.startDate} → {selectedTask.finishDate}]
              </span>
            </div>
            {selectedTask.critical && (
              <span className="px-2 py-0.5 rounded text-[11px] font-bold bg-rose-100 text-rose-800 border border-rose-200">
                Critical Path (Zero Float)
              </span>
            )}
            {conflictSet.has(selectedTask.id) && (
              <span className="px-2 py-0.5 rounded text-[11px] font-bold bg-amber-100 text-amber-800 border border-amber-200">
                Resource Conflict Active
              </span>
            )}
          </div>

          <div className="flex flex-wrap items-center gap-4 text-gray-600">
            <div>
              <span className="text-gray-400">Duration:</span>{' '}
              <span className="font-semibold text-gray-800">{selectedTask.duration}d</span>
            </div>
            <div>
              <span className="text-gray-400">Slack:</span>{' '}
              <span className="font-semibold text-gray-800">{selectedTask.totalSlack}d</span>
            </div>

            {canEdit && onUpdateTaskSchedule && selectedTask.status !== 'COMPLETED' && (
              <div className="flex items-center gap-2 bg-white border border-gray-200 rounded-lg px-2 py-1">
                <span className="text-[10px] font-bold text-gray-400 uppercase">Adjust:</span>
                <button
                  type="button"
                  disabled={savingTaskId === selectedTask.id}
                  onClick={() => handleKeyboardAdjust(selectedTask, -1, 0)}
                  className="p-1 rounded hover:bg-gray-100 text-gray-700 disabled:opacity-40"
                  aria-label="Shift task start earlier by 1 day"
                  title="Shift start -1 day"
                >
                  <ChevronLeft className="w-3.5 h-3.5" />
                </button>
                <button
                  type="button"
                  disabled={savingTaskId === selectedTask.id}
                  onClick={() => handleKeyboardAdjust(selectedTask, 1, 0)}
                  className="p-1 rounded hover:bg-gray-100 text-gray-700 disabled:opacity-40"
                  aria-label="Shift task start later by 1 day"
                  title="Shift start +1 day"
                >
                  <ChevronRight className="w-3.5 h-3.5" />
                </button>
                <span className="w-px h-4 bg-gray-200" />
                <button
                  type="button"
                  disabled={savingTaskId === selectedTask.id || selectedTask.duration <= 1}
                  onClick={() => handleKeyboardAdjust(selectedTask, 0, -1)}
                  className="p-1 rounded hover:bg-gray-100 text-gray-700 disabled:opacity-40"
                  aria-label="Decrease task duration by 1 day"
                  title="Decrease duration"
                >
                  <Minus className="w-3.5 h-3.5" />
                </button>
                <button
                  type="button"
                  disabled={savingTaskId === selectedTask.id}
                  onClick={() => handleKeyboardAdjust(selectedTask, 0, 1)}
                  className="p-1 rounded hover:bg-gray-100 text-gray-700 disabled:opacity-40"
                  aria-label="Increase task duration by 1 day"
                  title="Increase duration"
                >
                  <Plus className="w-3.5 h-3.5" />
                </button>
              </div>
            )}

            <button
              type="button"
              onClick={() => setSelectedTask(null)}
              className="text-gray-400 hover:text-gray-700 p-1 rounded transition"
              aria-label="Close task details"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
