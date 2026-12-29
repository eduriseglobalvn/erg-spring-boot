-- One-time codes that hand a web session over to the ERG Exam desktop app: the web puts the code in the link that opens the app,
-- the app swaps it for a session of its own. Only the hash is kept; a row lives one minute and is deleted when used.
CREATE TABLE auth_app_codes (
    code_hash varchar(64) PRIMARY KEY,
    tenant_id varchar(255) NOT NULL,
    user_id varchar(255) NOT NULL,
    expires_at timestamp with time zone NOT NULL
);

CREATE INDEX idx_auth_app_codes_user ON auth_app_codes (tenant_id, user_id);

ALTER TABLE auth_app_codes ENABLE ROW LEVEL SECURITY;
CREATE POLICY auth_app_codes_tenant_isolation ON auth_app_codes
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
