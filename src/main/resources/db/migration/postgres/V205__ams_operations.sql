-- AMS operations: contract documents, movements with signatures and minutes, incidents, audit rounds and scans,
-- tasks, frozen depreciation periods, sheet links and the admin activity log. Tenant-isolated like V204.
ALTER TABLE ams_contracts ADD COLUMN IF NOT EXISTS document_file_id varchar(128);
ALTER TABLE ams_contracts ADD COLUMN IF NOT EXISTS document_url varchar(512);
ALTER TABLE ams_contracts ADD COLUMN IF NOT EXISTS document_name varchar(255);
ALTER TABLE ams_contracts ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;
ALTER TABLE ams_rooms ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;

-- kind: handover, recall, transfer, lend. Effects on the assets happen once, when the movement is signed.
CREATE TABLE IF NOT EXISTS ams_movements (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    code varchar(32) NOT NULL,
    kind varchar(16) NOT NULL CHECK (kind IN ('handover', 'recall', 'transfer', 'lend')),
    status varchar(24) NOT NULL DEFAULT 'draft'
        CHECK (status IN ('draft', 'pending_approval', 'approved', 'installing', 'signed', 'cancelled')),
    school_id varchar(255),
    room_id varchar(36),
    contract_id varchar(36),
    to_name varchar(255),
    from_label varchar(255) NOT NULL,
    to_label varchar(255) NOT NULL,
    note text,
    created_by varchar(36),
    created_by_name varchar(255) NOT NULL,
    signed_at timestamp with time zone,
    signer_name varchar(255),
    signature_key varchar(255),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_movements_code UNIQUE (tenant_id, code)
);
CREATE INDEX IF NOT EXISTS idx_ams_movements_tenant ON ams_movements(tenant_id, created_at DESC);

CREATE TABLE IF NOT EXISTS ams_movement_items (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    movement_id varchar(36) NOT NULL REFERENCES ams_movements(id) ON DELETE CASCADE,
    asset_id varchar(36) NOT NULL REFERENCES ams_assets(id) ON DELETE CASCADE,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_movement_items UNIQUE (movement_id, asset_id)
);
CREATE INDEX IF NOT EXISTS idx_ams_movement_items_asset ON ams_movement_items(asset_id);

CREATE TABLE IF NOT EXISTS ams_minutes (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    code varchar(32) NOT NULL,
    movement_id varchar(36) NOT NULL REFERENCES ams_movements(id) ON DELETE CASCADE,
    title varchar(500) NOT NULL,
    signed_at timestamp with time zone,
    signer_name varchar(255),
    drive_file_id varchar(128),
    file_url varchar(512),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_minutes_code UNIQUE (tenant_id, code),
    CONSTRAINT uq_ams_minutes_movement UNIQUE (movement_id)
);

CREATE TABLE IF NOT EXISTS ams_incidents (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    code varchar(32) NOT NULL,
    asset_id varchar(36) NOT NULL REFERENCES ams_assets(id) ON DELETE CASCADE,
    title varchar(500) NOT NULL,
    severity varchar(8) NOT NULL CHECK (severity IN ('low', 'medium', 'high')),
    status varchar(16) NOT NULL DEFAULT 'open'
        CHECK (status IN ('open', 'assigned', 'in_progress', 'waiting_parts', 'resolved')),
    source varchar(8) NOT NULL DEFAULT 'staff' CHECK (source IN ('qr', 'staff', 'audit')),
    reported_at timestamp with time zone NOT NULL DEFAULT now(),
    reporter_id varchar(36),
    reporter_name varchar(255) NOT NULL,
    assignee_name varchar(255),
    resolved_at timestamp with time zone,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_incidents_code UNIQUE (tenant_id, code)
);
CREATE INDEX IF NOT EXISTS idx_ams_incidents_tenant ON ams_incidents(tenant_id, status, reported_at DESC);
CREATE INDEX IF NOT EXISTS idx_ams_incidents_asset ON ams_incidents(asset_id);

CREATE TABLE IF NOT EXISTS ams_audit_rounds (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    code varchar(32) NOT NULL,
    school_id varchar(255) NOT NULL,
    status varchar(16) NOT NULL DEFAULT 'planned' CHECK (status IN ('planned', 'in_progress', 'done')),
    due_date date NOT NULL,
    expected integer NOT NULL DEFAULT 0,
    created_by varchar(36),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_audit_rounds_code UNIQUE (tenant_id, code)
);

-- One scan per asset code and round, so a re-sent scan changes nothing. asset_id is null for a code nobody knows.
CREATE TABLE IF NOT EXISTS ams_audit_scans (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    round_id varchar(36) NOT NULL REFERENCES ams_audit_rounds(id) ON DELETE CASCADE,
    room_id varchar(36),
    asset_code varchar(64) NOT NULL,
    asset_id varchar(36) REFERENCES ams_assets(id) ON DELETE SET NULL,
    outcome varchar(8) NOT NULL CHECK (outcome IN ('found', 'extra')),
    scanned_by varchar(36),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_audit_scans UNIQUE (round_id, asset_code)
);

CREATE TABLE IF NOT EXISTS ams_tasks (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    kind varchar(16) NOT NULL CHECK (kind IN ('incident', 'install', 'audit', 'label')),
    title varchar(500) NOT NULL,
    school_id varchar(255),
    due_at timestamp with time zone,
    status varchar(8) NOT NULL DEFAULT 'todo' CHECK (status IN ('todo', 'doing', 'done')),
    ref_id varchar(64) NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_tasks_ref UNIQUE (tenant_id, kind, ref_id)
);

-- A closed period keeps what was computed on closing; it is never computed again.
CREATE TABLE IF NOT EXISTS ams_depreciation_periods (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    period varchar(7) NOT NULL,
    total_cost bigint NOT NULL,
    accumulated bigint NOT NULL,
    book_value bigint NOT NULL,
    this_month bigint NOT NULL,
    closed_by varchar(36),
    closed_at timestamp with time zone NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_depreciation_periods UNIQUE (tenant_id, period)
);

CREATE TABLE IF NOT EXISTS ams_depreciation_rows (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    period_id varchar(36) NOT NULL REFERENCES ams_depreciation_periods(id) ON DELETE CASCADE,
    asset_id varchar(36) NOT NULL,
    asset_code varchar(32) NOT NULL,
    category_name varchar(255),
    school_name varchar(255),
    cost bigint NOT NULL,
    monthly bigint NOT NULL,
    accumulated bigint NOT NULL,
    book_value bigint NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ams_depreciation_rows_period ON ams_depreciation_rows(period_id, asset_code);

CREATE TABLE IF NOT EXISTS ams_sheet_links (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    title varchar(255) NOT NULL,
    url varchar(512) NOT NULL,
    tabs text NOT NULL DEFAULT '',
    schedule varchar(64) NOT NULL DEFAULT '',
    last_run_at timestamp with time zone,
    last_status varchar(8) CHECK (last_status IN ('ok', 'error')),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS ams_activity_log (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    at timestamp with time zone NOT NULL DEFAULT now(),
    actor_id varchar(36) NOT NULL,
    actor_name varchar(255) NOT NULL,
    action varchar(64) NOT NULL,
    target_type varchar(32) NOT NULL,
    target_id varchar(64) NOT NULL,
    summary varchar(500) NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ams_activity_log_tenant ON ams_activity_log(tenant_id, at DESC);

DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['ams_movements', 'ams_movement_items', 'ams_minutes', 'ams_incidents', 'ams_audit_rounds',
        'ams_audit_scans', 'ams_tasks', 'ams_depreciation_periods', 'ams_depreciation_rows', 'ams_sheet_links',
        'ams_activity_log']
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
        EXECUTE format('DROP POLICY IF EXISTS %I ON %I', t || '_tenant_isolation', t);
        EXECUTE format($p$CREATE POLICY %I ON %I
            USING (
                (SELECT current_setting('app.maintenance_mode', true)) = 'true'
                OR (nullif((SELECT current_setting('app.tenant_id', true)), '') IS NOT NULL
                    AND tenant_id = (SELECT current_setting('app.tenant_id', true)))
            )
            WITH CHECK (
                (SELECT current_setting('app.maintenance_mode', true)) = 'true'
                OR (nullif((SELECT current_setting('app.tenant_id', true)), '') IS NOT NULL
                    AND tenant_id = (SELECT current_setting('app.tenant_id', true)))
            )$p$, t || '_tenant_isolation', t);
    END LOOP;
END $$;
