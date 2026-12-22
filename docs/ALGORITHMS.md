# Syncora — Scheduling, CPM, Conflict & Optimization Algorithms

All deterministic scheduling mathematics, topological ordering, working-day calendars, conflict analysis, and bounded schedule optimization execute in the Java Spring Boot backend (`com.prs.scheduler`, `com.prs.cpm`, `com.prs.delay`, `com.prs.optimization`). Neither the frontend UI nor the Python AI service is permitted to override deterministic scheduling invariants silently.

---

## 1. Directed Acyclic Graph & Topological Ordering (`SchedulingEngine`)

- **Graph Model**: Tasks $V$ and dependencies $E$ form a Directed Acyclic Graph (DAG) across all four precedence modes:
  - `FINISH_TO_START` (`FS`) — successor begins after predecessor finishes (plus lag).
  - `START_TO_START` (`SS`) — successor starts no earlier than predecessor starts.
  - `FINISH_TO_FINISH` (`FF`) — successor finishes no earlier than predecessor finishes.
  - `START_TO_FINISH` (`SF`) — successor finishes no earlier than predecessor starts.
- **Kahn's Algorithm**: Priority-aware topological sorting computes in-degrees across valid in-project tasks and resolves zero-in-degree frontiers cleanly (`O(V + E)` graph traversal; priority comparator adds `O(V log V)`).
- **Circular Dependency Prevention**: Adding a dependency or scheduling a graph containing a cycle throws an explicit `IllegalStateException` before persisting invalid transitions.

---

## 2. Critical Path Method & Zero-Float Chain (`CriticalPathService`)

- **Zero-Duration Milestones**: Tasks with `estimatedDuration == 0` are treated as instant milestones (`EF = ES`, `LF = LS`).
- **Forward Pass**: Computes `EarlyStart` ($ES$) and `EarlyFinish` ($EF$) in topological order honoring task earliest start bounds, predecessor precedence constraints, and lag days.
- **Backward Pass**: Starting from project completion horizon $\max(EF)$, traverses reverse topological order to compute `LateFinish` ($LF$) and `LateStart` ($LS$).
- **Total Slack & Critical Path**: $\text{TotalSlack} = LS - ES$. Tasks with $\text{TotalSlack} \le 0$ lie on one or more Critical Paths, sorted deterministically by `(earlyStart, id)`.

```mermaid
flowchart LR
    A["Build Task DAG (FS/SS/FF/SF)"] --> B["Kahn Topological Sort"]
    B --> C{"Visited == |V|?"}
    C -- No --> D["Reject Cyclic Dependency Graph"]
    C -- Yes --> E["Forward Pass (ES, EF)"]
    E --> F["Backward Pass (LS, LF)"]
    F --> G["Slack = LS - ES & Critical Paths"]
    G --> H["Detect Conflicts & Deadline Feasibility"]
```

---

## 3. Configurable Working-Day Calendar (`WorkingDayCalculator` & `WorkCalendarConfig`)

Working-day stepping accounts for:
- Configurable organization weekend days (`organizations.weekend_days`, default `SATURDAY,SUNDAY`), organization holidays (`organization_holidays`), worker unavailability overrides (`blockedDates`), daily working hours (`daily_working_hours`), and organization timezone (`time_zone`).
- Consistent inclusive duration semantics: a task of duration $d > 0$ working days starting on working day $S$ occupies working days $S \dots \text{addWorkingDays}(S, d - 1)$, while $d = 0$ marks a single-date milestone.

---

## 4. Resource Conflict Detection (`ConflictDetector`)

- Uses **numeric database IDs** (`workerId`, `taskId1`, `taskId2`, `projectId1`, `projectId2`) rather than display strings so duplicate task names across projects never mask or collide conflicts.
- Evaluates overlapping active working-day windows across worker capacity commits (`allocationPercentage`) vs. daily capacity (`8h` / configurable shift), vendor assignment separation (vendors do not exhaust internal worker hours), unavailable staff, dependency violations, and deadline slips.
- **Concurrency Safety**: `TaskAssignmentService` acquires `PESSIMISTIC_WRITE` row locks (`WorkerRepository.findByIdForUpdate` / `VendorRepository.findByIdForUpdate`) before checking overlaps inside `@Transactional` boundaries.

---

## 5. Multi-Objective Bounded Optimizer (`ScheduleOptimizationService`)

Evaluates bounded structural changes (`worker reassignments`, `vendor substitutions`, and `task start-date shifts` stored with Jackson `JavaTimeModule`) against hard constraints via `CandidateValidator` (skill prerequisites, `AVAILABLE` status, precedence validity, completed-task immutability).

Supported ranking objectives in `CandidateEvaluator`:
- `MINIMUM_DURATION` — prioritizes project completion days saved.
- `MINIMUM_OVERLOAD` — prioritizes eliminating concurrent resource conflicts.
- `MINIMUM_COST` — favors vendor offloading cost efficiency and zero overtime risk.
- `BALANCED` — weighted composite combining deadline adherence, conflict elimination, duration savings, and low schedule churn.

---

## 6. Synthetic Benchmarking Results & Methodology

`SchedulingEdgeCasesAndBenchmarkTest` executes deterministic synthetic DAG scheduling and conflict detection runs across **100**, **500**, **1,000**, and **5,000** tasks (fan-out dependency chains with overlapping worker assignments across 5-day cycles, measuring wall-clock `System.nanoTime()` and JVM heap delta).

### Environment
- **CPU**: 13th Gen Intel(R) Core(TM) i5-13420H
- **System Memory**: 15.7 GB RAM
- **JVM**: Eclipse Temurin Java 21.0.2 (`21.0.2+13`)

### Observed Measurements

| Task Count | Total Execution Time | CPM + Topological Schedule | Resource Conflict Scan | JVM Heap Delta | Detected Conflicts | Critical Path Tasks |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **100** | 19.97 ms | 6.05 ms | 13.92 ms | 1.09 MB | 188 | 18 |
| **500** | 142.53 ms | 14.35 ms | 128.17 ms | 15.99 MB | 5,928 | 98 |
| **1,000** | 206.49 ms | 26.17 ms | 180.32 ms | 62.97 MB | 24,353 | 198 |
| **5,000** | 2,020.66 ms | 132.18 ms | 1,888.47 ms | 325.96 MB | 621,753 | 998 |

### Algorithmic Observations & Limitations
- Topological sorting and CPM forward/backward passes scale linearly at $O(V + E)$, completing 5,000 interdependent tasks in **132.18 ms**.
- Pairwise overlap checks on densely assigned synthetic cohorts grow quadratically in the number of assignments sharing a worker ($O(n_w^2)$ per worker), dominating the **1,888.47 ms** scan at 5,000 synthetic tasks. Sweep-line interval partitioning is documented as a future optimization for ultra-high-density single-worker schedules.
