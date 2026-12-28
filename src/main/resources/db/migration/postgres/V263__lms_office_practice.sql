-- ERG Practice (desktop app, hands-on Word/Excel/PowerPoint exams graded on the student's PC).
-- The LMS neither authors nor grades these exams: it stores which exam a teacher gave to which class and the
-- results the app sends back. Nothing here touches lms_assignments / lms_attempts, XP, pets or ranks.
CREATE TABLE lms_practice_assignments (
    tenant_id varchar(255) NOT NULL,
    id varchar(36) PRIMARY KEY,
    class_id varchar(64) NOT NULL,
    exam_id varchar(128) NOT NULL,
    title varchar(255) NOT NULL,
    app varchar(16) NOT NULL CHECK (app IN ('word', 'excel', 'powerpoint')),
    task_count integer NOT NULL,
    pass_score integer NOT NULL CHECK (pass_score BETWEEN 0 AND 1000),
    kind varchar(16) NOT NULL CHECK (kind IN ('training', 'testing')),
    open_at timestamp with time zone,
    due_at timestamp with time zone,
    closed_at timestamp with time zone,
    -- Teacher delete hides the assignment and keeps the results students already sent.
    deleted_at timestamp with time zone,
    assigned_by varchar(255) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL
);

CREATE INDEX idx_lms_practice_assignments_class ON lms_practice_assignments (tenant_id, class_id, created_at DESC);

ALTER TABLE lms_practice_assignments ENABLE ROW LEVEL SECURITY;
CREATE POLICY lms_practice_assignments_tenant_isolation ON lms_practice_assignments
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

-- One row per hand-in. The score (0..1000) is computed by the app and stored as sent.
CREATE TABLE lms_practice_attempts (
    tenant_id varchar(255) NOT NULL,
    id varchar(36) PRIMARY KEY,
    assignment_id varchar(36) NOT NULL REFERENCES lms_practice_assignments (id) ON DELETE CASCADE,
    student_id varchar(64) NOT NULL,
    client_attempt_id varchar(64) NOT NULL,
    started_at timestamp with time zone NOT NULL,
    finished_at timestamp with time zone NOT NULL,
    duration_seconds integer NOT NULL,
    score integer NOT NULL CHECK (score BETWEEN 0 AND 1000),
    passed boolean NOT NULL,
    correct_count integer NOT NULL,
    task_count integer NOT NULL,
    late boolean NOT NULL DEFAULT false,
    tasks jsonb NOT NULL DEFAULT '[]'::jsonb,
    created_at timestamp with time zone NOT NULL,
    CONSTRAINT uq_lms_practice_attempts_client UNIQUE (tenant_id, assignment_id, student_id, client_attempt_id)
);

CREATE INDEX idx_lms_practice_attempts_student ON lms_practice_attempts (tenant_id, student_id, assignment_id);

ALTER TABLE lms_practice_attempts ENABLE ROW LEVEL SECURITY;
CREATE POLICY lms_practice_attempts_tenant_isolation ON lms_practice_attempts
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

-- "Cho làm lại" on a testing assignment: each row is one extra attempt for one student (as lms_attempt_grants).
-- Rows are never updated: their count raises the attempt limit, and they are the audit trail.
CREATE TABLE lms_practice_retake_grants (
    tenant_id varchar(255) NOT NULL,
    id varchar(36) PRIMARY KEY,
    assignment_id varchar(36) NOT NULL REFERENCES lms_practice_assignments (id) ON DELETE CASCADE,
    student_id varchar(64) NOT NULL,
    granted_by varchar(255) NOT NULL,
    granted_at timestamp with time zone NOT NULL
);

CREATE INDEX idx_lms_practice_retake_grants_student ON lms_practice_retake_grants (tenant_id, assignment_id, student_id);

ALTER TABLE lms_practice_retake_grants ENABLE ROW LEVEL SECURITY;
CREATE POLICY lms_practice_retake_grants_tenant_isolation ON lms_practice_retake_grants
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

-- Holiday looks of the desktop app. Global on purpose (no tenant column, no RLS): the sign-in screen reads the
-- active one before anybody is logged in. repeat_yearly rows compare month-day only and may wrap over New Year.
CREATE TABLE app_holiday_themes (
    id varchar(36) PRIMARY KEY,
    code varchar(64) NOT NULL UNIQUE,
    name varchar(120) NOT NULL,
    greeting varchar(200) NOT NULL,
    motif varchar(16) NOT NULL CHECK (motif IN ('blossom', 'snow', 'lantern', 'star', 'flower', 'firework', 'none')),
    color_1 varchar(7) NOT NULL,
    color_2 varchar(7) NOT NULL,
    color_3 varchar(7) NOT NULL,
    start_date date NOT NULL,
    end_date date NOT NULL,
    repeat_yearly boolean NOT NULL DEFAULT false,
    enabled boolean NOT NULL DEFAULT true,
    priority integer NOT NULL DEFAULT 0,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL
);

INSERT INTO app_holiday_themes
    (id, code, name, greeting, motif, color_1, color_2, color_3, start_date, end_date, repeat_yearly, priority, created_at, updated_at)
VALUES
    ('aht_new_year', 'NEW_YEAR', 'Năm mới', 'Chúc mừng năm mới', 'firework',
     '#1D4ED8', '#7C3AED', '#F59E0B', DATE '2026-12-28', DATE '2027-01-03', true, 0, now(), now()),
    ('aht_tet_2027', 'TET_2027', 'Tết Nguyên đán', 'Chúc mừng năm mới Đinh Mùi', 'blossom',
     '#C8102E', '#E4572E', '#F5B700', DATE '2027-01-30', DATE '2027-02-12', false, 10, now(), now()),
    ('aht_tet_2028', 'TET_2028', 'Tết Nguyên đán', 'Chúc mừng năm mới Mậu Thân', 'blossom',
     '#C8102E', '#E4572E', '#F5B700', DATE '2028-01-19', DATE '2028-02-01', false, 10, now(), now()),
    ('aht_women_day', 'WOMEN_DAY', 'Quốc tế Phụ nữ 8/3', 'Chúc mừng ngày 8/3', 'flower',
     '#DB2777', '#F472B6', '#FBBF24', DATE '2027-03-05', DATE '2027-03-09', true, 0, now(), now()),
    ('aht_reunification', 'REUNIFICATION', 'Giải phóng miền Nam 30/4, Quốc tế Lao động 1/5', 'Mừng ngày thống nhất đất nước', 'star',
     '#C8102E', '#DA251D', '#FFCD00', DATE '2027-04-26', DATE '2027-05-02', true, 0, now(), now()),
    ('aht_national_day', 'NATIONAL_DAY', 'Quốc khánh 2/9', 'Mừng Quốc khánh 2/9', 'star',
     '#C8102E', '#DA251D', '#FFCD00', DATE '2027-08-28', DATE '2027-09-03', true, 0, now(), now()),
    ('aht_mid_autumn_2027', 'MID_AUTUMN_2027', 'Tết Trung thu', 'Trung thu vui vẻ', 'lantern',
     '#1E1B4B', '#B45309', '#F59E0B', DATE '2027-09-08', DATE '2027-09-16', false, 10, now(), now()),
    ('aht_mid_autumn_2028', 'MID_AUTUMN_2028', 'Tết Trung thu', 'Trung thu vui vẻ', 'lantern',
     '#1E1B4B', '#B45309', '#F59E0B', DATE '2028-09-26', DATE '2028-10-04', false, 10, now(), now()),
    ('aht_teachers_day', 'TEACHERS_DAY', 'Ngày Nhà giáo Việt Nam 20/11', 'Tri ân thầy cô 20/11', 'flower',
     '#B91C1C', '#E11D48', '#F59E0B', DATE '2027-11-15', DATE '2027-11-21', true, 0, now(), now()),
    ('aht_christmas', 'CHRISTMAS', 'Giáng sinh', 'Giáng sinh an lành', 'snow',
     '#0F5132', '#B91C1C', '#F8FAFC', DATE '2027-12-10', DATE '2027-12-27', true, 0, now(), now());
