-- "Gán lớp phụ trách": a school manager links a teacher to the classes they are in charge of, so the teacher
-- gets the school and those classes without a homeroom role, homework or a timetable.
CREATE TABLE class_teachers (
    id                varchar(36)  PRIMARY KEY,
    created_at        timestamptz  NOT NULL,
    updated_at        timestamptz  NOT NULL,
    tenant_id         varchar(64)  NOT NULL,
    academic_class_id varchar(36)  NOT NULL,
    teacher_user_id   varchar(36)  NOT NULL,
    CONSTRAINT uq_class_teachers UNIQUE (tenant_id, academic_class_id, teacher_user_id)
);
CREATE INDEX idx_class_teachers_teacher ON class_teachers (tenant_id, teacher_user_id);

ALTER TABLE class_teachers ENABLE ROW LEVEL SECURITY;
CREATE POLICY class_teachers_tenant_isolation ON class_teachers
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
