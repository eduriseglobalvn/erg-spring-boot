-- Teacher's remark ("NHẬN XÉT") per student of a class, the last column of the class score sheet.
CREATE TABLE IF NOT EXISTS lms_student_remarks (
    tenant_id varchar(255) NOT NULL,
    class_id varchar(36) NOT NULL,
    student_id varchar(36) NOT NULL,
    remark varchar(500) NOT NULL,
    version bigint NOT NULL DEFAULT 1,
    updated_by varchar(36) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    PRIMARY KEY (tenant_id, class_id, student_id)
);

CREATE INDEX idx_lms_student_remarks_student ON lms_student_remarks (tenant_id, student_id);

ALTER TABLE lms_student_remarks ENABLE ROW LEVEL SECURITY;
CREATE POLICY lms_student_remarks_tenant_isolation ON lms_student_remarks
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

INSERT INTO permission_bindings (
    id, permission_id, surface_type, surface_identifier, description, enforced, created_at, updated_at
)
SELECT
    'pb_' || substr(md5(permission.name || ':lms-student-remark-graphql'), 1, 32),
    permission.id,
    'GRAPHQL',
    'Mutation.upsertClassStudentRemark',
    'Tenant/class-scoped LMS student remark',
    true,
    now(),
    now()
FROM permissions permission
WHERE permission.name = 'lms.grade.write'
ON CONFLICT (permission_id, surface_type, surface_identifier) DO UPDATE
SET enforced = true, description = EXCLUDED.description, updated_at = now();
