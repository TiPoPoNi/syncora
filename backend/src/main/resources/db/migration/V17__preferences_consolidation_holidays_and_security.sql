-- V17 Migration: Consolidate User Preferences, Organization Work Calendars & Holidays,
-- Optimization Vendor Substitutions, and JWT Token Version Invalidation
-- Cross-compatible with PostgreSQL 16 and H2 (PostgreSQL mode)

-- 1. JWT session invalidation version counter on users
ALTER TABLE users ADD COLUMN IF NOT EXISTS token_version INTEGER NOT NULL DEFAULT 0;

-- 2. Configurable organization working calendar & holidays
ALTER TABLE organizations ADD COLUMN IF NOT EXISTS weekend_days VARCHAR(64) DEFAULT 'SATURDAY,SUNDAY';
ALTER TABLE organizations ADD COLUMN IF NOT EXISTS daily_working_hours INTEGER DEFAULT 8;
ALTER TABLE organizations ADD COLUMN IF NOT EXISTS time_zone VARCHAR(64) DEFAULT 'Asia/Kolkata';

CREATE TABLE IF NOT EXISTS organization_holidays (
    id BIGSERIAL PRIMARY KEY,
    organization_id BIGINT NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    holiday_date DATE NOT NULL,
    name VARCHAR(150) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_org_holiday UNIQUE (organization_id, holiday_date)
);

CREATE INDEX IF NOT EXISTS idx_org_holidays_org_date
    ON organization_holidays (organization_id, holiday_date);

-- 3. Optimization vendor substitution JSON payload persistence
ALTER TABLE schedule_alternatives ADD COLUMN IF NOT EXISTS proposed_vendor_substitutions TEXT;

-- 4. Consolidate notification_preferences into authoritative user_preferences model
ALTER TABLE user_preferences ADD COLUMN IF NOT EXISTS recommendation_alerts_notify BOOLEAN DEFAULT TRUE;

INSERT INTO user_preferences (
    user_id,
    in_app_notifications,
    email_notifications,
    task_assignments_notify,
    deadline_reminders_notify,
    vendor_delay_notify,
    recommendation_alerts_notify
)
SELECT
    np.user_id,
    COALESCE(np.in_app_enabled, TRUE),
    COALESCE(np.email_enabled, FALSE),
    COALESCE(np.task_assignments_enabled, TRUE),
    COALESCE(np.deadline_reminders_enabled, TRUE),
    COALESCE(np.delay_alerts_enabled, TRUE),
    COALESCE(np.recommendation_alerts_enabled, TRUE)
FROM notification_preferences np
WHERE NOT EXISTS (
    SELECT 1 FROM user_preferences up WHERE up.user_id = np.user_id
);
