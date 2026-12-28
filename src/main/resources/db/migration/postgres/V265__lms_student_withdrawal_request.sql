-- erg-system#586: a teacher reports that a student left; the academic office confirms (student archived, login off)
-- or rejects. The request lives on the student row so the roster keeps the student until the office decides.
alter table lms_students
    add column withdrawal_requested_at timestamptz,
    add column withdrawal_requested_by varchar(255),
    add column withdrawal_reason varchar(500);
