-- Score sheet per student and subject: the teacher's manual classification (with its required comment) and bonus points (+/-).
CREATE TABLE IF NOT EXISTS lms_gradebook_student_notes (
    tenant_id varchar(255) NOT NULL,
    class_id varchar(36) NOT NULL,
    subject_id varchar(100) NOT NULL,
    student_id varchar(36) NOT NULL,
    classification varchar(8),
    classification_comment varchar(500),
    bonus_score numeric(6,2),
    version bigint NOT NULL DEFAULT 1,
    updated_by varchar(36) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    PRIMARY KEY (tenant_id, class_id, subject_id, student_id)
);

CREATE INDEX IF NOT EXISTS idx_lms_gradebook_student_notes_sheet
    ON lms_gradebook_student_notes (tenant_id, class_id, subject_id);

ALTER TABLE lms_gradebook_student_notes ENABLE ROW LEVEL SECURITY;
CREATE POLICY lms_gradebook_student_notes_tenant_isolation ON lms_gradebook_student_notes
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

INSERT INTO permission_bindings (
    id, permission_id, surface_type, surface_identifier, description, enforced, created_at, updated_at
)
SELECT
    'pb_' || substr(md5(permission.name || ':lms-gradebook-student-note-graphql'), 1, 32),
    permission.id,
    'GRAPHQL',
    'Mutation.upsertGradebookStudentNote',
    'Tenant/class-scoped LMS score sheet classification and bonus',
    true,
    now(),
    now()
FROM permissions permission
WHERE permission.name = 'lms.grade.write'
ON CONFLICT (permission_id, surface_type, surface_identifier) DO UPDATE
SET enforced = true, description = EXCLUDED.description, updated_at = now();
