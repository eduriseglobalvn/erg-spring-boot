-- BUG-055 (owner 11/12/2026): the colour scheme a student picks on "Tài khoản" follows the account across devices.
-- One row per account; no row means the default light scheme. StudentThemeService checks the value.

CREATE TABLE IF NOT EXISTS student_theme (
    tenant_id   varchar(255) NOT NULL,
    user_id     varchar(255) NOT NULL,
    -- StudentThemeService.THEMES
    theme       varchar(16)  NOT NULL,
    updated_at  timestamp with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, user_id)
);

ALTER TABLE student_theme ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_theme_tenant_isolation ON student_theme
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

-- Tenant-leading lookup for the policy contract (its table parser stops at the first ")", before the primary key).
CREATE INDEX IF NOT EXISTS idx_student_theme_tenant ON student_theme (tenant_id);
