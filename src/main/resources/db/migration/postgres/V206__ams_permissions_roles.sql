-- AMS (IT asset management) permissions and roles. The application also writes these from
-- PermissionCatalog / BusinessRoleCatalog at startup; this migration makes a fresh database consistent first.
-- read = view, manage = add/edit/hand over/scan, delete = remove assets, finance = values and depreciation,
-- admin = audit log, users and category rules.
INSERT INTO permission_groups (id, created_at, updated_at, name, label, display_order)
VALUES ('pg_ams', now(), now(), 'ams', 'IT assets', 119)
ON CONFLICT (name) DO UPDATE SET
    label = EXCLUDED.label,
    display_order = EXCLUDED.display_order,
    updated_at = now();

INSERT INTO permissions (
    id, created_at, updated_at, name, group_name, label, description,
    resource, action, portal, supported_scope, is_system, status
)
VALUES
    ('perm_ams_read', now(), now(), 'ams.read', 'ams',
     'View IT assets', 'View assets, lots, schools, rooms, movements, incidents and audits',
     'ams', 'read', 'ams', 'tenant', false, 'ACTIVE'),
    ('perm_ams_manage', now(), now(), 'ams.manage', 'ams',
     'Manage IT assets', 'Add and edit assets, pair QR labels, hand over, report and handle incidents, audit',
     'ams', 'manage', 'ams', 'tenant', false, 'ACTIVE'),
    ('perm_ams_delete', now(), now(), 'ams.delete', 'ams',
     'Delete IT assets', 'Delete assets',
     'ams', 'delete', 'ams', 'tenant', false, 'ACTIVE'),
    ('perm_ams_finance', now(), now(), 'ams.finance', 'ams',
     'IT asset finance', 'See cost and book value, run and close depreciation',
     'ams', 'finance', 'ams', 'tenant', false, 'ACTIVE'),
    ('perm_ams_admin', now(), now(), 'ams.admin', 'ams',
     'Administer IT assets', 'Audit log, users and permissions, category rules',
     'ams', 'admin', 'ams', 'tenant', false, 'ACTIVE'),
    ('perm_ams_workspace_access', now(), now(), 'ams.workspace.access', 'ams',
     'AMS workspace', 'Open the IT asset portal',
     'ams', 'workspace', 'ams', 'tenant', false, 'ACTIVE')
ON CONFLICT (name) DO UPDATE
SET group_name = EXCLUDED.group_name,
    label = EXCLUDED.label,
    description = EXCLUDED.description,
    resource = EXCLUDED.resource,
    action = EXCLUDED.action,
    portal = EXCLUDED.portal,
    supported_scope = EXCLUDED.supported_scope,
    is_system = EXCLUDED.is_system,
    status = EXCLUDED.status,
    updated_at = now();

INSERT INTO roles (id, created_at, updated_at, name, description, is_default)
SELECT v.id, now(), now(), v.name, v.description, false
FROM (VALUES
    ('role_ams_admin', 'ams_admin', 'IT assets: full access including audit log and users'),
    ('role_ams_manager', 'ams_manager', 'IT assets: manage, delete and finance'),
    ('role_ams_staff', 'ams_staff', 'IT assets: daily work, no delete or finance')
) AS v(id, name, description)
WHERE NOT EXISTS (SELECT 1 FROM roles r WHERE r.id = v.id OR lower(r.name) = v.name);

INSERT INTO role_permissions (role_id, permission_id)
SELECT g.role_id, p.id
FROM (VALUES
    ('role_ams_admin', 'ams.read'), ('role_ams_admin', 'ams.manage'), ('role_ams_admin', 'ams.delete'),
    ('role_ams_admin', 'ams.finance'), ('role_ams_admin', 'ams.admin'), ('role_ams_admin', 'ams.workspace.access'),
    ('role_ams_manager', 'ams.read'), ('role_ams_manager', 'ams.manage'), ('role_ams_manager', 'ams.delete'),
    ('role_ams_manager', 'ams.finance'), ('role_ams_manager', 'ams.workspace.access'),
    ('role_ams_staff', 'ams.read'), ('role_ams_staff', 'ams.manage'), ('role_ams_staff', 'ams.workspace.access'),
    -- the AMS portal's own timekeeping screens
    ('role_ams_admin', 'timekeeping.self'), ('role_ams_admin', 'timekeeping.approve'),
    ('role_ams_manager', 'timekeeping.self'), ('role_ams_manager', 'timekeeping.approve'),
    ('role_ams_staff', 'timekeeping.self')
) AS g(role_id, permission_name)
JOIN permissions p ON p.name = g.permission_name
WHERE EXISTS (SELECT 1 FROM roles r WHERE r.id = g.role_id)
  AND NOT EXISTS (
      SELECT 1 FROM role_permissions existing
      WHERE existing.role_id = g.role_id AND existing.permission_id = p.id
  );
