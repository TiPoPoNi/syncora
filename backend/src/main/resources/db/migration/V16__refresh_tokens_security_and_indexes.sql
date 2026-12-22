-- V16 Migration: Refresh Tokens, Security Hardening, and Composite Scheduling Indexes

-- 1. Persistent Refresh Token Store (revocation + rotation + session expiration)
CREATE TABLE IF NOT EXISTS refresh_tokens (
    id BIGSERIAL PRIMARY KEY,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    organization_id BIGINT REFERENCES organizations(id) ON DELETE SET NULL,
    expires_at TIMESTAMP NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    revoked_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by_ip VARCHAR(64)
);

CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user_revoked ON refresh_tokens(user_id, revoked);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_expires ON refresh_tokens(expires_at);

-- 2. Additional Composite Indexes for N+1 Elimination, Conflict Detection & Capacity Queries
CREATE INDEX IF NOT EXISTS idx_task_assignments_worker_status ON task_assignments(worker_id, status);
CREATE INDEX IF NOT EXISTS idx_tasks_project_status_dates ON tasks(project_id, status, planned_start_date, planned_finish_date);
CREATE INDEX IF NOT EXISTS idx_tasks_project_priority ON tasks(project_id, priority);
CREATE INDEX IF NOT EXISTS idx_projects_client ON projects(client_id);
CREATE INDEX IF NOT EXISTS idx_projects_manager ON projects(manager_id);
