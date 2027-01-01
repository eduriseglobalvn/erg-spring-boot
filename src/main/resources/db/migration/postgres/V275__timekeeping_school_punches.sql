-- Extra IN/OUT at the school (erg-system#584 part 2). Kept apart from tk_punches: nothing here counts towards a paid
-- day. An assignment is a person, a school and weekly period slots; the times come from the published timetable.
CREATE TABLE IF NOT EXISTS tk_school_assignments (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    school_id varchar(255) NOT NULL,
    user_id varchar(36) NOT NULL,
    slots jsonb NOT NULL,
    starts_on date NOT NULL,
    ends_on date NOT NULL,
    stopped_at timestamp with time zone,
    stopped_by varchar(36),
    continues_id varchar(36) REFERENCES tk_school_assignments(id), -- the row a slot change closed
    created_by varchar(36) NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT ck_tk_school_assignments_dates CHECK (ends_on >= starts_on)
);
CREATE INDEX IF NOT EXISTS idx_tk_school_assignments_user ON tk_school_assignments(tenant_id, user_id);
CREATE INDEX IF NOT EXISTS idx_tk_school_assignments_school ON tk_school_assignments(tenant_id, school_id);

CREATE TABLE IF NOT EXISTS tk_school_punches (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    assignment_id varchar(36) NOT NULL REFERENCES tk_school_assignments(id),
    school_id varchar(255) NOT NULL,
    user_id varchar(36) NOT NULL,
    work_date date NOT NULL,
    direction varchar(3) NOT NULL CHECK (direction IN ('IN', 'OUT')),
    server_time timestamp with time zone NOT NULL,
    site_id varchar(36) NOT NULL REFERENCES tk_sites(id),
    lat numeric(9,6) NOT NULL CHECK (lat BETWEEN -90 AND 90),
    lng numeric(9,6) NOT NULL CHECK (lng BETWEEN -180 AND 180),
    accuracy_m integer NOT NULL CHECK (accuracy_m >= 0),
    distance_m integer NOT NULL CHECK (distance_m >= 0),
    first_start timestamp with time zone NOT NULL,
    last_end timestamp with time zone NOT NULL,
    late_minutes integer NOT NULL DEFAULT 0 CHECK (late_minutes >= 0),
    idempotency_key varchar(100) NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_tk_school_punches_key UNIQUE (tenant_id, user_id, idempotency_key),
    CONSTRAINT uq_tk_school_punches_day UNIQUE (tenant_id, user_id, school_id, work_date, direction)
);
CREATE INDEX IF NOT EXISTS idx_tk_school_punches_school_date ON tk_school_punches(tenant_id, school_id, work_date);
-- one day of every school: the reminder job and the tracking screen
CREATE INDEX IF NOT EXISTS idx_tk_school_punches_date ON tk_school_punches(tenant_id, work_date);
CREATE INDEX IF NOT EXISTS idx_tk_school_punches_site ON tk_school_punches(site_id);
CREATE INDEX IF NOT EXISTS idx_tk_school_punches_assignment ON tk_school_punches(assignment_id);

ALTER TABLE tk_school_assignments ENABLE ROW LEVEL SECURITY;
ALTER TABLE tk_school_assignments FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tk_school_assignments_tenant_isolation ON tk_school_assignments;
CREATE POLICY tk_school_assignments_tenant_isolation ON tk_school_assignments
    USING (
        current_setting('app.maintenance_mode', true) = 'true'
        OR (nullif(current_setting('app.tenant_id', true), '') IS NOT NULL
            AND tenant_id = current_setting('app.tenant_id', true))
    )
    WITH CHECK (
        current_setting('app.maintenance_mode', true) = 'true'
        OR (nullif(current_setting('app.tenant_id', true), '') IS NOT NULL
            AND tenant_id = current_setting('app.tenant_id', true))
    );

ALTER TABLE tk_school_punches ENABLE ROW LEVEL SECURITY;
ALTER TABLE tk_school_punches FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tk_school_punches_tenant_isolation ON tk_school_punches;
CREATE POLICY tk_school_punches_tenant_isolation ON tk_school_punches
    USING (
        current_setting('app.maintenance_mode', true) = 'true'
        OR (nullif(current_setting('app.tenant_id', true), '') IS NOT NULL
            AND tenant_id = current_setting('app.tenant_id', true))
    )
    WITH CHECK (
        current_setting('app.maintenance_mode', true) = 'true'
        OR (nullif(current_setting('app.tenant_id', true), '') IS NOT NULL
            AND tenant_id = current_setting('app.tenant_id', true))
    );
