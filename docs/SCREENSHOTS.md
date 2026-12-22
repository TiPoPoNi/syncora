# SYNCORA — Verified Application Screenshots Gallery

Every screenshot below was captured directly from the running **SYNCORA** application using Playwright Chromium (`scripts/capture_screenshots.mjs`) against the Nexora Technologies synthetic demonstration dataset (`desktop: 1440x900`, `mobile: 390x844`).

---

## Executive Workspace & Core Scheduling

| # | Screen | Preview |
| :-: | :--- | :--- |
| 01 | **Login & Identity Portal** — Multi-tenant workspace code (`NEX`), Employee ID / email sign-in, password reset, and organization onboarding. | [![Login](screenshots/01-login.png)](screenshots/01-login.png) |
| 02 | **Executive Dashboard** — Active project KPIs, projects requiring attention, team workload capacity, and quick actions. | [![Executive Dashboard](screenshots/02-executive-dashboard.png)](screenshots/02-executive-dashboard.png) |
| 23 | **Notifications Center** — Database-backed in-app notifications (`RESOURCE_CONFLICT`, `RECOMMENDATION_PROPOSED`, `TASK_DELAYED`). | [![Notifications](screenshots/23-notifications.png)](screenshots/23-notifications.png) |

---

## Project & Task Execution

| # | Screen | Preview |
| :-: | :--- | :--- |
| 03 | **Projects Overview** — Portfolio progress table, status filters, priority badges, and independent schedule/task/deliverable links. | [![Projects Overview](screenshots/03-projects-overview.png)](screenshots/03-projects-overview.png) |
| 04 | **Create Project Modal** — Client, project manager, deadline, and scope validation under active tenant context. | [![Create Project](screenshots/04-create-project.png)](screenshots/04-create-project.png) |
| 05 | **Task Management Ledger** — Task duration, worker assignments, progress bars, and dependency counts. | [![Task Management](screenshots/05-task-management.png)](screenshots/05-task-management.png) |
| 06 | **Dependencies & Stage Gates** — Interactive predecessor/successor linking with DAG cycle validation and stage-gate inspection. | [![Task Dependencies](screenshots/06-task-dependencies.png)](screenshots/06-task-dependencies.png) |

---

## Interactive Gantt Chart, CPM & Optimization

| # | Screen | Preview |
| :-: | :--- | :--- |
| 07 | **Interactive Gantt Chart** — Drag-to-shift & edge-resize task bars, SVG precedence arrows, zoom controls (`Compact` / `Day` / `Wide`), today line, and float badges. | [![Gantt Chart](screenshots/07-gantt-chart.png)](screenshots/07-gantt-chart.png) |
| 08 | **Critical Path Method (CPM)** — Zero-float task chain, ES/EF/LS/LF schedule table, and earliest projected completion. | [![Critical Path](screenshots/08-critical-path.png)](screenshots/08-critical-path.png) |
| 09 | **Delay Impact Analysis** — Approved baseline comparison and downstream delay ripple calculation. | [![Delay Impact](screenshots/09-delay-impact.png)](screenshots/09-delay-impact.png) |
| 10 | **Resource Conflict Detection** — Cross-project overlap detector flagging overallocated staff with feasibility status. | [![Resource Conflicts](screenshots/10-resource-conflicts.png)](screenshots/10-resource-conflicts.png) |
| 11 | **Multi-Objective Optimizer** — Candidate schedule evaluation ranking alternatives by deadline feasibility, conflict resolution, and disruption cost. | [![Schedule Optimization](screenshots/11-schedule-optimization.png)](screenshots/11-schedule-optimization.png) |

---

## People, Resources, Procurement & Deliverables

| # | Screen | Preview |
| :-: | :--- | :--- |
| 12 | **Clients Directory** — Commissioning client organizations and linked project counts. | [![Clients](screenshots/12-clients-directory.png)](screenshots/12-clients-directory.png) |
| 13 | **Workforce & Skills Roster** — Technical skills matrix, daily shift capacities, and availability statuses. | [![Workforce](screenshots/13-workforce-management.png)](screenshots/13-workforce-management.png) |
| 14 | **Vendor & Supplier Directory** — External contractor registry and validated CSV bulk import pipeline. | [![Vendors](screenshots/14-vendor-management.png)](screenshots/14-vendor-management.png) |
| 15 | **Cost & Budget Management** — Approved budget vs. PO commitments vs. actual expenses with category breakdown and over-delivery controls. | [![Budget Management](screenshots/15-budget-management.png)](screenshots/15-budget-management.png) |
| 16 | **Deliverables & Stage-Gate Approvals** — Document versioning, confidential access flags, and formal approval sign-offs. | [![Deliverables](screenshots/16-deliverables-approvals.png)](screenshots/16-deliverables-approvals.png) |

---

## Analytics, AI/ML Intelligence, Integrations & Governance

| # | Screen | Preview |
| :-: | :--- | :--- |
| 17 | **Portfolio BI Analytics** — Multi-project KPI scorecard, resource utilization, vendor reliability, and CSV export. | [![Portfolio Analytics](screenshots/17-portfolio-analytics.png)](screenshots/17-portfolio-analytics.png) |
| 18 | **ML Delay Risk & Outcomes** — Sample-count governance gate (`>= 100` validated records), delay reasons, and worker delivery reliability. | [![ML Delay Risk](screenshots/18-ml-delay-risk.png)](screenshots/18-ml-delay-risk.png) |
| 19 | **AI Scheduling Assistant** — Context-grounded project intelligence with source citations and read-only safety guardrails. | [![AI Assistant](screenshots/19-ai-assistant.png)](screenshots/19-ai-assistant.png) |
| 28 | **What-If Delay Simulation** — Non-persistent hypothetical slippage simulation comparing deterministic CPM impact. | [![What-If Simulation](screenshots/28-what-if-simulation.png)](screenshots/28-what-if-simulation.png) |
| 20 | **Integrations, Webhooks & API Keys** — Google/Outlook OAuth calendar sync, `.ics` export, signed webhooks, and scoped API tokens. | [![Integrations](screenshots/20-integrations-apis.png)](screenshots/20-integrations-apis.png) |
| 21 | **Organization & RBAC Governance** — Member employee IDs (`NEX-EMP-*`), roles (`ORGANIZATION_OWNER`, `PROJECT_MANAGER`, `WORKER`), invitations, and profile change approvals. | [![Organization Governance](screenshots/21-organization-management.png)](screenshots/21-organization-management.png) |
| 22 | **Preferences & Security Settings** — Profile updates, theme/density appearance, localization, notification toggles, and password change controls. | [![Settings](screenshots/22-settings-preferences.png)](screenshots/22-settings-preferences.png) |

---

## Mobile Responsive Views (`390 × 844` Phone Chrome)

| Dashboard | Projects | Tasks | Schedule |
| :---: | :---: | :---: | :---: |
| [![Mobile Dashboard](screenshots/24-mobile-dashboard.png)](screenshots/24-mobile-dashboard.png) | [![Mobile Projects](screenshots/25-mobile-projects.png)](screenshots/25-mobile-projects.png) | [![Mobile Tasks](screenshots/26-mobile-tasks.png)](screenshots/26-mobile-tasks.png) | [![Mobile Schedule](screenshots/27-mobile-schedule.png)](screenshots/27-mobile-schedule.png) |
