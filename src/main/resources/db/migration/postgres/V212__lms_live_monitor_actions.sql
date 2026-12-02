-- Teacher actions from the live progress page, and two more facts per attempt for it.

-- Time on each question (runtime question id -> ms, visible tab only) and the device of the latest open.
ALTER TABLE lms_attempt_activity ADD COLUMN IF NOT EXISTS question_ms jsonb NOT NULL DEFAULT '{}'::jsonb;
ALTER TABLE lms_attempt_activity ADD COLUMN IF NOT EXISTS focus_question varchar(128);
ALTER TABLE lms_attempt_activity ADD COLUMN IF NOT EXISTS focus_since timestamp with time zone;
ALTER TABLE lms_attempt_activity ADD COLUMN IF NOT EXISTS device varchar(16);

-- "Nhắc em chưa nộp": the last reminder per student and assignment. One row per pair, so the 10-minute limit is a
-- conditional upsert that two teachers clicking at once cannot both pass.
CREATE TABLE IF NOT EXISTS lms_assignment_reminders (
    tenant_id varchar(255) NOT NULL,
    assignment_id varchar(36) NOT NULL,
    student_id varchar(36) NOT NULL,
    reminded_by varchar(255) NOT NULL,
    reminded_at timestamp with time zone NOT NULL,
    PRIMARY KEY (tenant_id, assignment_id, student_id)
);

-- Tenant-leading lookup for the policy contract (its table parser stops at the first ")", before the key above).
CREATE INDEX idx_lms_assignment_reminders_tenant ON lms_assignment_reminders (tenant_id, assignment_id);

ALTER TABLE lms_assignment_reminders ENABLE ROW LEVEL SECURITY;
CREATE POLICY lms_assignment_reminders_tenant_isolation ON lms_assignment_reminders
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

-- "Cho làm lại": each row is one extra attempt granted to one student on a testing assignment, with who and when.
-- Rows are never updated or deleted: they are the audit trail, and their count raises the attempt limit.
CREATE TABLE IF NOT EXISTS lms_attempt_grants (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    assignment_id varchar(36) NOT NULL,
    student_id varchar(36) NOT NULL,
    granted_by varchar(255) NOT NULL,
    granted_at timestamp with time zone NOT NULL
);

CREATE INDEX idx_lms_attempt_grants_student ON lms_attempt_grants (tenant_id, assignment_id, student_id);

ALTER TABLE lms_attempt_grants ENABLE ROW LEVEL SECURITY;
CREATE POLICY lms_attempt_grants_tenant_isolation ON lms_attempt_grants
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
