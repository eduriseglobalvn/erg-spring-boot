-- A missing IN can be explained too: the approver sees and confirms the IN time the teacher proposes.
ALTER TABLE tk_requests ADD COLUMN proposed_in time;

-- Taps on the punch button that never became a punch (no network, server down, refused). They count for nothing:
-- the server clock still decides every punch. They are evidence for whoever corrects the day.
CREATE TABLE tk_punch_attempts (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    user_id varchar(36) NOT NULL,
    work_date date NOT NULL,
    direction varchar(3) NOT NULL CHECK (direction IN ('IN', 'OUT')),
    -- As told by the device, so never trusted as a punch time.
    tapped_at timestamp with time zone NOT NULL,
    reason varchar(100),
    idempotency_key varchar(100) NOT NULL,
    -- When the server received it.
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_tk_punch_attempts_key UNIQUE (tenant_id, user_id, idempotency_key)
);
CREATE INDEX idx_tk_punch_attempts_user_date ON tk_punch_attempts(tenant_id, user_id, work_date);

ALTER TABLE tk_punch_attempts ENABLE ROW LEVEL SECURITY;
ALTER TABLE tk_punch_attempts FORCE ROW LEVEL SECURITY;
CREATE POLICY tk_punch_attempts_tenant_isolation ON tk_punch_attempts
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
