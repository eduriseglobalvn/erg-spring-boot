-- Exams for the desktop app that teachers write on the web LMS. A draft is private to its author; publishing builds a package
-- without the answer files and stores it in lms_practice_packages under exam_id.
CREATE TABLE lms_practice_drafts (
    tenant_id varchar(255) NOT NULL,
    id varchar(64) NOT NULL,
    exam_id varchar(100) NOT NULL,
    owner_id varchar(255) NOT NULL,
    title varchar(240) NOT NULL,
    app varchar(16) NOT NULL CHECK (app IN ('word', 'excel', 'powerpoint')),
    course varchar(120) NOT NULL,
    minutes integer NOT NULL,
    pass_score integer NOT NULL CHECK (pass_score BETWEEN 0 AND 1000),
    -- Projects with their tasks, rules, suggestions and file names; the bytes of a file live in the private object store under its id.
    projects jsonb NOT NULL DEFAULT '[]'::jsonb,
    -- The last trial run on real Office; null once projects, tasks or files changed after it.
    trial jsonb,
    -- Derived from projects and trial on every write, so the list never reads the documents above.
    state varchar(16) NOT NULL CHECK (state IN ('draft', 'untested', 'failed', 'ready')),
    project_count integer NOT NULL,
    task_count integer NOT NULL,
    version bigint NOT NULL,
    content_version bigint NOT NULL,
    published_at timestamp with time zone,
    -- Nothing changed since published_at.
    published_current boolean NOT NULL DEFAULT false,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    PRIMARY KEY (tenant_id, id),
    UNIQUE (tenant_id, exam_id)
);

CREATE INDEX idx_lms_practice_drafts_owner ON lms_practice_drafts (tenant_id, owner_id, updated_at DESC);
-- Which classes have an exam: asked once per draft in the list.
CREATE INDEX idx_lms_practice_assignments_exam ON lms_practice_assignments (tenant_id, exam_id);

ALTER TABLE lms_practice_drafts ENABLE ROW LEVEL SECURITY;
CREATE POLICY lms_practice_drafts_tenant_isolation ON lms_practice_drafts
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
