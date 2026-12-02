-- AMS (IT asset management) foundation: categories, assets and their history, purchase lots, QR label print jobs,
-- room capture sessions, photos, plus the room and contract tables the asset screens join. Every table is
-- tenant-isolated like V132. Money is whole VND (bigint). Schools are plain ids into education_units.
CREATE TABLE IF NOT EXISTS ams_code_counters (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    kind varchar(32) NOT NULL,
    scope varchar(64) NOT NULL,
    last_value bigint NOT NULL DEFAULT 0,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_code_counters UNIQUE (tenant_id, kind, scope)
);

CREATE TABLE IF NOT EXISTS ams_categories (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    code varchar(8) NOT NULL,
    name varchar(255) NOT NULL,
    useful_life_months integer NOT NULL CHECK (useful_life_months BETWEEN 1 AND 240),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_categories_code UNIQUE (tenant_id, code)
);

-- Rooms and contracts are managed by the schools/operations part of AMS; assets only reference them.
CREATE TABLE IF NOT EXISTS ams_rooms (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    school_id varchar(255) NOT NULL,
    name varchar(255) NOT NULL,
    seat_count integer NOT NULL DEFAULT 0 CHECK (seat_count >= 0),
    grid_rows integer NOT NULL DEFAULT 0 CHECK (grid_rows >= 0),
    grid_cols integer NOT NULL DEFAULT 0 CHECK (grid_cols >= 0),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ams_rooms_school ON ams_rooms(tenant_id, school_id);

CREATE TABLE IF NOT EXISTS ams_contracts (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    code varchar(64) NOT NULL,
    kind varchar(16) NOT NULL CHECK (kind IN ('partnership', 'rental', 'sale')),
    school_id varchar(255) NOT NULL,
    start_date date NOT NULL,
    end_date date,
    monthly_fee bigint CHECK (monthly_fee >= 0),
    status varchar(16) NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'active', 'ended')),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_contracts_code UNIQUE (tenant_id, code)
);

CREATE TABLE IF NOT EXISTS ams_lots (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    code varchar(32) NOT NULL,
    supplier varchar(255) NOT NULL,
    invoice_no varchar(64) NOT NULL,
    purchase_date date NOT NULL,
    created_by varchar(36),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_lots_code UNIQUE (tenant_id, code),
    CONSTRAINT uq_ams_lots_invoice UNIQUE (tenant_id, supplier, invoice_no)
);

CREATE TABLE IF NOT EXISTS ams_lot_lines (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    lot_id varchar(36) NOT NULL REFERENCES ams_lots(id) ON DELETE CASCADE,
    line_no integer NOT NULL,
    category_id varchar(36) NOT NULL REFERENCES ams_categories(id),
    model varchar(255) NOT NULL,
    quantity integer NOT NULL CHECK (quantity BETWEEN 1 AND 1000),
    unit_cost bigint CHECK (unit_cost >= 0),
    warranty_months integer NOT NULL DEFAULT 0 CHECK (warranty_months BETWEEN 0 AND 240),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ams_lot_lines_lot ON ams_lot_lines(lot_id);

CREATE TABLE IF NOT EXISTS ams_assets (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    code varchar(32) NOT NULL,
    qr_token varchar(32) NOT NULL,
    category_id varchar(36) NOT NULL REFERENCES ams_categories(id),
    model varchar(255) NOT NULL,
    serial varchar(128),
    board_uuid varchar(64),
    status varchar(16) NOT NULL DEFAULT 'in_stock'
        CHECK (status IN ('in_stock', 'deployed', 'in_repair', 'lent', 'lost', 'retired')),
    ownership varchar(16) NOT NULL DEFAULT 'unassigned'
        CHECK (ownership IN ('unassigned', 'partnership', 'rental', 'sold')),
    school_id varchar(255),
    room_id varchar(36),
    seat_no integer CHECK (seat_no > 0),
    contract_id varchar(36),
    lot_id varchar(36) REFERENCES ams_lots(id),
    owner_user_name varchar(255),
    purchase_date date,
    acceptance_date date,
    cost bigint CHECK (cost >= 0),
    depreciation_months integer CHECK (depreciation_months BETWEEN 1 AND 240),
    warranty_until date,
    label_state varchar(8) NOT NULL DEFAULT 'none' CHECK (label_state IN ('none', 'printed', 'paired')),
    note text,
    created_by varchar(36),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_assets_code UNIQUE (tenant_id, code),
    CONSTRAINT uq_ams_assets_qr UNIQUE (qr_token)
);
CREATE INDEX IF NOT EXISTS idx_ams_assets_tenant_status ON ams_assets(tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_ams_assets_school ON ams_assets(tenant_id, school_id);
CREATE INDEX IF NOT EXISTS idx_ams_assets_room ON ams_assets(tenant_id, room_id);
CREATE INDEX IF NOT EXISTS idx_ams_assets_lot ON ams_assets(tenant_id, lot_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ams_assets_serial ON ams_assets(tenant_id, lower(serial)) WHERE serial IS NOT NULL;
-- One asset per seat of a room.
CREATE UNIQUE INDEX IF NOT EXISTS uq_ams_assets_seat ON ams_assets(room_id, seat_no)
    WHERE room_id IS NOT NULL AND seat_no IS NOT NULL;

-- kind: created, label_paired, moved, incident, repaired, audited, edited, depreciated.
CREATE TABLE IF NOT EXISTS ams_asset_events (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    asset_id varchar(36) NOT NULL REFERENCES ams_assets(id) ON DELETE CASCADE,
    at timestamp with time zone NOT NULL DEFAULT now(),
    kind varchar(16) NOT NULL,
    title varchar(500) NOT NULL,
    actor_id varchar(36),
    actor_name varchar(255) NOT NULL,
    ref_code varchar(64),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ams_asset_events_asset ON ams_asset_events(asset_id, at DESC);
CREATE INDEX IF NOT EXISTS idx_ams_asset_events_tenant ON ams_asset_events(tenant_id, at DESC);

CREATE TABLE IF NOT EXISTS ams_print_jobs (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    code varchar(32) NOT NULL,
    title varchar(255) NOT NULL,
    print_order varchar(8) NOT NULL DEFAULT 'code' CHECK (print_order IN ('seat', 'code', 'serial')),
    printed_at timestamp with time zone,
    created_by varchar(36),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_print_jobs_code UNIQUE (tenant_id, code)
);

CREATE TABLE IF NOT EXISTS ams_print_job_items (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    job_id varchar(36) NOT NULL REFERENCES ams_print_jobs(id) ON DELETE CASCADE,
    asset_id varchar(36) NOT NULL REFERENCES ams_assets(id) ON DELETE CASCADE,
    state varchar(8) NOT NULL DEFAULT 'pending' CHECK (state IN ('pending', 'paired', 'damaged')),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_print_job_items UNIQUE (job_id, asset_id)
);
CREATE INDEX IF NOT EXISTS idx_ams_print_job_items_asset ON ams_print_job_items(asset_id);

CREATE TABLE IF NOT EXISTS ams_capture_sessions (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    code varchar(32) NOT NULL,
    school_id varchar(255) NOT NULL,
    room_id varchar(36) NOT NULL REFERENCES ams_rooms(id),
    expires_at timestamp with time zone NOT NULL,
    created_by varchar(36),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_capture_sessions_code UNIQUE (tenant_id, code)
);

-- result: match, filled, no_serial, mismatch, unknown (pending rows are derived, never stored).
CREATE TABLE IF NOT EXISTS ams_capture_rows (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    session_id varchar(36) NOT NULL REFERENCES ams_capture_sessions(id) ON DELETE CASCADE,
    host_name varchar(128) NOT NULL,
    serial varchar(128),
    board_uuid varchar(64),
    model varchar(255),
    asset_id varchar(36) REFERENCES ams_assets(id) ON DELETE SET NULL,
    seat_no integer,
    result varchar(16) NOT NULL CHECK (result IN ('match', 'filled', 'no_serial', 'mismatch', 'unknown')),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_capture_rows_host UNIQUE (session_id, host_name)
);

-- Private R2/local object keys (ams/<tenant>/<yyyy>/<MM>/<uuid>.<ext>); bytes never live in the database.
CREATE TABLE IF NOT EXISTS ams_photos (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    asset_id varchar(36) NOT NULL REFERENCES ams_assets(id) ON DELETE CASCADE,
    storage_key varchar(255) NOT NULL,
    content_type varchar(32) NOT NULL,
    size_bytes integer NOT NULL CHECK (size_bytes > 0),
    uploaded_by varchar(36),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ams_photos_asset ON ams_photos(asset_id);

-- Same policy as V132 (as rewritten by V198: current_setting wrapped so it is evaluated once per statement).
DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['ams_code_counters', 'ams_categories', 'ams_rooms', 'ams_contracts', 'ams_lots',
        'ams_lot_lines', 'ams_assets', 'ams_asset_events', 'ams_print_jobs', 'ams_print_job_items',
        'ams_capture_sessions', 'ams_capture_rows', 'ams_photos']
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
