CREATE TABLE IF NOT EXISTS ams_labels (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    token varchar(32) NOT NULL,
    batch_code varchar(32) NOT NULL,
    asset_id varchar(36) REFERENCES ams_assets(id) ON DELETE SET NULL,
    linked_at timestamp with time zone,
    linked_by varchar(36),
    created_by varchar(36),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_ams_labels_token UNIQUE (token)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ams_labels_asset ON ams_labels(asset_id) WHERE asset_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_ams_labels_batch ON ams_labels(tenant_id, batch_code);

CREATE TABLE IF NOT EXISTS ams_asset_accessories (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    asset_id varchar(36) NOT NULL REFERENCES ams_assets(id) ON DELETE CASCADE,
    kind varchar(16) NOT NULL CHECK (kind IN ('monitor', 'keyboard', 'mouse', 'other')),
    serial varchar(128),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ams_asset_accessories_asset ON ams_asset_accessories(asset_id);

-- Same policy as V207.
DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['ams_labels', 'ams_asset_accessories']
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
