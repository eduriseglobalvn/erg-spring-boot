-- Access control (IAM): what the console «Quản lý truy cập» writes, owned by the authorization module.
-- A custom role is a row of the global roles table (id role_c_...) with its permissions in role_permissions, so
-- user_role_assignments keeps working unchanged; iam_role_profiles makes that role belong to one tenant.
-- Direct user grants stay in user_role_assignments. Nothing here changes what an existing account can do.

CREATE TABLE IF NOT EXISTS iam_role_profiles (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(36) NOT NULL,
    role_id varchar(36) NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    kind varchar(16) NOT NULL CHECK (kind IN ('CUSTOM', 'BUILT_IN')),
    label varchar(120),
    description varchar(1000),
    scope_types varchar(64),
    based_on varchar(36),
    version bigint NOT NULL DEFAULT 1,
    created_by varchar(36) NOT NULL,
    updated_by varchar(36) NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_iam_role_profiles_role UNIQUE (tenant_id, role_id),
    CONSTRAINT ck_iam_role_profiles_custom CHECK (kind = 'BUILT_IN' OR (label IS NOT NULL AND scope_types IS NOT NULL))
);
-- A custom role belongs to one tenant only; a built-in role has one bookkeeping row (its version) per tenant.
CREATE UNIQUE INDEX IF NOT EXISTS ux_iam_role_profiles_custom_role ON iam_role_profiles(role_id) WHERE kind = 'CUSTOM';
CREATE UNIQUE INDEX IF NOT EXISTS ux_iam_role_profiles_label ON iam_role_profiles(tenant_id, lower(label)) WHERE kind = 'CUSTOM';

-- Per-tenant switches of the built-in roles: effective permissions = catalog permissions + GRANT - REVOKE.
CREATE TABLE IF NOT EXISTS iam_role_adjustments (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(36) NOT NULL,
    role_id varchar(36) NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    permission varchar(120) NOT NULL,
    effect varchar(8) NOT NULL CHECK (effect IN ('GRANT', 'REVOKE')),
    updated_by varchar(36) NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_iam_role_adjustments UNIQUE (tenant_id, role_id, permission),
    CONSTRAINT ck_iam_role_adjustments_no_wildcard CHECK (permission NOT LIKE '%*%')
);
CREATE INDEX IF NOT EXISTS idx_iam_role_adjustments_role ON iam_role_adjustments(role_id);

CREATE TABLE IF NOT EXISTS iam_groups (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(36) NOT NULL,
    name varchar(120) NOT NULL,
    description varchar(1000),
    created_by varchar(36) NOT NULL,
    updated_by varchar(36) NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    deleted_at timestamp with time zone,
    deleted_by varchar(36)
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_iam_groups_name ON iam_groups(tenant_id, lower(name)) WHERE deleted_at IS NULL;

CREATE TABLE IF NOT EXISTS iam_group_members (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(36) NOT NULL,
    group_id varchar(36) NOT NULL REFERENCES iam_groups(id) ON DELETE CASCADE,
    user_id varchar(36) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    added_by varchar(36) NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_iam_group_members UNIQUE (group_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_iam_group_members_user ON iam_group_members(tenant_id, user_id);
CREATE INDEX IF NOT EXISTS idx_iam_group_members_user_fk ON iam_group_members(user_id);

CREATE TABLE IF NOT EXISTS iam_group_grants (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(36) NOT NULL,
    group_id varchar(36) NOT NULL REFERENCES iam_groups(id) ON DELETE CASCADE,
    role_id varchar(36) NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    scope_type varchar(32) NOT NULL CHECK (scope_type IN ('TENANT', 'CENTER', 'SCHOOL', 'CLASS')),
    scope_id varchar(36),
    expires_at timestamp with time zone,
    granted_by varchar(36) NOT NULL,
    grant_reason varchar(500),
    revoked_at timestamp with time zone,
    revoked_by varchar(36),
    revoke_reason varchar(500),
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT ck_iam_group_grants_scope CHECK ((scope_type = 'TENANT') = (scope_id IS NULL))
);
CREATE INDEX IF NOT EXISTS idx_iam_group_grants_group ON iam_group_grants(tenant_id, group_id) WHERE revoked_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_iam_group_grants_role ON iam_group_grants(role_id);

-- Why a direct grant was given: user_role_assignments is a core table and has no such column.
CREATE TABLE IF NOT EXISTS iam_grant_notes (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(36) NOT NULL,
    assignment_id varchar(36) NOT NULL REFERENCES user_role_assignments(id) ON DELETE CASCADE,
    reason varchar(500) NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT uq_iam_grant_notes_assignment UNIQUE (assignment_id)
);

ALTER TABLE iam_role_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE iam_role_profiles FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS iam_role_profiles_tenant_isolation ON iam_role_profiles;
CREATE POLICY iam_role_profiles_tenant_isolation ON iam_role_profiles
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

ALTER TABLE iam_role_adjustments ENABLE ROW LEVEL SECURITY;
ALTER TABLE iam_role_adjustments FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS iam_role_adjustments_tenant_isolation ON iam_role_adjustments;
CREATE POLICY iam_role_adjustments_tenant_isolation ON iam_role_adjustments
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

ALTER TABLE iam_groups ENABLE ROW LEVEL SECURITY;
ALTER TABLE iam_groups FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS iam_groups_tenant_isolation ON iam_groups;
CREATE POLICY iam_groups_tenant_isolation ON iam_groups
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

ALTER TABLE iam_group_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE iam_group_members FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS iam_group_members_tenant_isolation ON iam_group_members;
CREATE POLICY iam_group_members_tenant_isolation ON iam_group_members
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

ALTER TABLE iam_group_grants ENABLE ROW LEVEL SECURITY;
ALTER TABLE iam_group_grants FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS iam_group_grants_tenant_isolation ON iam_group_grants;
CREATE POLICY iam_group_grants_tenant_isolation ON iam_group_grants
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

ALTER TABLE iam_grant_notes ENABLE ROW LEVEL SECURITY;
ALTER TABLE iam_grant_notes FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS iam_grant_notes_tenant_isolation ON iam_grant_notes;
CREATE POLICY iam_grant_notes_tenant_isolation ON iam_grant_notes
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
