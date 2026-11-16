-- Training head (Trưởng phòng Đào tạo) and HR. Named school.* so approval chains can use
-- SCHOOL_ROLE:TRAINING_HEAD / SCHOOL_ROLE:HR (ApprovalChainResolver resolves SCHOOL_ROLE:X to role school.x).
INSERT INTO roles (id, created_at, updated_at, name, description, is_default)
SELECT 'role_school_training_head', now(), now(), 'school.training_head', 'Training head: academic operations plus approval of teaching hours and timekeeping', false
WHERE NOT EXISTS (SELECT 1 FROM roles WHERE id = 'role_school_training_head' OR lower(name) = 'school.training_head');

INSERT INTO roles (id, created_at, updated_at, name, description, is_default)
SELECT 'role_school_hr', now(), now(), 'school.hr', 'HR: approves timekeeping, views timesheets and locks periods', false
WHERE NOT EXISTS (SELECT 1 FROM roles WHERE id = 'role_school_hr' OR lower(name) = 'school.hr');

-- The training head does everything pdt_operator does today.
INSERT INTO role_permissions (role_id, permission_id)
SELECT 'role_school_training_head', source.permission_id
FROM role_permissions source
WHERE source.role_id = 'role_pdt_operator'
  AND EXISTS (SELECT 1 FROM roles WHERE id = 'role_school_training_head')
  AND NOT EXISTS (
      SELECT 1 FROM role_permissions existing
      WHERE existing.role_id = 'role_school_training_head' AND existing.permission_id = source.permission_id
  );

INSERT INTO role_permissions (role_id, permission_id)
SELECT role.id, permission.id
FROM roles role
JOIN permissions permission ON permission.name IN ('timekeeping.self', 'timekeeping.approve')
WHERE role.id IN ('role_school_training_head', 'role_school_hr')
  AND NOT EXISTS (
      SELECT 1 FROM role_permissions existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );

-- HR closes the month: timesheet views and period lock.
INSERT INTO role_permissions (role_id, permission_id)
SELECT role.id, permission.id
FROM roles role
JOIN permissions permission ON permission.name = 'timekeeping.manage'
WHERE role.id = 'role_school_hr'
  AND NOT EXISTS (
      SELECT 1 FROM role_permissions existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
