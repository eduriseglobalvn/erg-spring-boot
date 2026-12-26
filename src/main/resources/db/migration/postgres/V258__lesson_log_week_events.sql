-- Phòng đào tạo confirms the class log of one teacher at one school for one week, which locks it until an admin reopens it.
-- Append only: the newest row of a (teacher, school, week) is its state, the older rows are the history.
CREATE TABLE lms_lesson_log_week_events (
    seq             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id       VARCHAR(255) NOT NULL,
    teacher_user_id VARCHAR(36) NOT NULL,
    school_id       VARCHAR(100) NOT NULL,
    week_start      DATE NOT NULL CHECK (EXTRACT(ISODOW FROM week_start) = 1),
    action          VARCHAR(20) NOT NULL CHECK (action IN ('APPROVED', 'REOPEN_REQUESTED', 'REOPEN_DECLINED', 'REOPENED')),
    actor_id        VARCHAR(36) NOT NULL,
    note            VARCHAR(500),
    created_at      TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_lms_lesson_log_week_events_week ON lms_lesson_log_week_events (tenant_id, week_start, teacher_user_id, school_id, seq DESC);

ALTER TABLE lms_lesson_log_week_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE lms_lesson_log_week_events FORCE ROW LEVEL SECURITY;
CREATE POLICY lms_lesson_log_week_events_tenant_isolation ON lms_lesson_log_week_events
    USING (current_setting('app.maintenance_mode', true) = 'true' OR tenant_id = nullif(current_setting('app.tenant_id', true), ''))
    WITH CHECK (current_setting('app.maintenance_mode', true) = 'true' OR tenant_id = nullif(current_setting('app.tenant_id', true), ''));
