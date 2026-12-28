-- Files of the ERG Practice desktop app. The LMS stores and hands them out, it neither opens nor grades them:
-- the exam as one package (starter documents, support files, instructions, rules), and the documents a student handed in.
-- The bytes live in the private object store; these rows only name them.
CREATE TABLE lms_practice_packages (
    tenant_id varchar(255) NOT NULL,
    exam_id varchar(100) NOT NULL,
    -- SHA-256 of the package: the app compares it with the copy it has, and checks the download by it.
    version varchar(64) NOT NULL,
    title varchar(240) NOT NULL,
    course varchar(120) NOT NULL,
    app varchar(16) NOT NULL CHECK (app IN ('word', 'excel', 'powerpoint')),
    minutes integer NOT NULL,
    task_count integer NOT NULL,
    pass_score integer NOT NULL CHECK (pass_score BETWEEN 0 AND 1000),
    size_bytes bigint NOT NULL,
    storage_key varchar(128) NOT NULL,
    uploaded_by varchar(255) NOT NULL,
    uploaded_at timestamp with time zone NOT NULL,
    PRIMARY KEY (tenant_id, exam_id)
);

ALTER TABLE lms_practice_packages ENABLE ROW LEVEL SECURITY;
CREATE POLICY lms_practice_packages_tenant_isolation ON lms_practice_packages
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

-- The finished documents of one hand-in, as one zip; null when the app sent none.
ALTER TABLE lms_practice_attempts ADD COLUMN file_key varchar(128);
ALTER TABLE lms_practice_attempts ADD COLUMN file_size bigint;
