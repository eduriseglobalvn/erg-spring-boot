-- What a student did on one running attempt, for the teacher's live progress view: how often the exam was opened,
-- how often and how long the student left the tab, and a bounded log (oldest entries dropped past 300).
-- Written on state changes only (open, hide, return, close, a question answered, hand-in), never on heartbeats.
CREATE TABLE IF NOT EXISTS lms_attempt_activity (
    attempt_id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    assignment_id varchar(36) NOT NULL,
    student_id varchar(36) NOT NULL,
    opens integer NOT NULL DEFAULT 0,
    tab_leaves integer NOT NULL DEFAULT 0,
    away_ms bigint NOT NULL DEFAULT 0,
    last_open_id varchar(64),
    last_opened_at timestamp with time zone,
    last_closed_at timestamp with time zone,
    hidden_since timestamp with time zone,
    handed_in_at timestamp with time zone,
    last_marks varchar(1000),
    log jsonb NOT NULL DEFAULT '[]'::jsonb,
    updated_at timestamp with time zone NOT NULL
);

CREATE INDEX idx_lms_attempt_activity_assignment ON lms_attempt_activity (tenant_id, assignment_id);

ALTER TABLE lms_attempt_activity ENABLE ROW LEVEL SECURITY;
CREATE POLICY lms_attempt_activity_tenant_isolation ON lms_attempt_activity
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
