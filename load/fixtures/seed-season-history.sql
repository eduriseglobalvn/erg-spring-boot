-- One school season of history on top of seed-postgres-scale.sql, for erg-student-home.js and erg-teacher-assign.js (erg-system#660).
-- The base fixture hands in every assignment on the same day, which hides what PET, wallet, rank and leaderboard reads
-- cost once a student has months of work. This spreads those hand-ins over the season and adds self-practice runs.
-- Idempotent, never drops or truncates. Only for the disposable erg_benchmark database.

\set ON_ERROR_STOP on
BEGIN;
SET LOCAL synchronous_commit = off;
SET LOCAL statement_timeout = 0;

-- Enrolled before the first assignment, or the season counts none of the work below.
UPDATE lms_students
SET created_at = timestamptz '2026-09-01 00:00+07'
WHERE id LIKE 'seed-lms-student-%' AND created_at > timestamptz '2026-09-01 00:00+07';

-- Slots 04..40 were given two to three days apart, newest first. Slots 01..03 stay open for the burst and exam scripts.
UPDATE lms_assignments
SET created_at = date_trunc('day', now()) - (right(id, 2)::int * 2.7 || ' days')::interval,
    start_at = date_trunc('day', now()) - (right(id, 2)::int * 2.7 || ' days')::interval,
    due_at = date_trunc('day', now()) - (right(id, 2)::int * 2.7 || ' days')::interval + interval '5 days'
WHERE id LIKE 'seed-assignment-%' AND right(id, 2) > '03';

-- Each student handed them in within the following two days with scores from 5 to 10; about one in ten was never done.
UPDATE lms_attempts attempt
SET started_at = work.at - interval '15 minutes', submitted_at = work.at, updated_at = work.at,
    score = work.score, percent = work.score * 10, passed = work.score >= 5
FROM (
    SELECT a.id, 5 + (right(a.student_id, 5)::int * 7 + right(a.assignment_id, 2)::int * 3) % 6 AS score,
           date_trunc('day', now()) - (right(a.assignment_id, 2)::int * 2.7 || ' days')::interval
               + ((right(a.student_id, 5)::int * 37) % 2800 || ' minutes')::interval AS at
    FROM lms_attempts a
    WHERE a.id LIKE 'att-%' AND right(a.assignment_id, 2) > '03'
) work
WHERE attempt.id = work.id;

DELETE FROM attempt_answers answer
USING lms_attempts attempt
WHERE answer.attempt_id = attempt.id AND attempt.id LIKE 'att-%' AND right(attempt.assignment_id, 2) > '03'
  AND (right(attempt.student_id, 5)::int + right(attempt.assignment_id, 2)::int) % 10 = 0;
DELETE FROM lms_attempts
WHERE id LIKE 'att-%' AND right(assignment_id, 2) > '03'
  AND (right(student_id, 5)::int + right(assignment_id, 2)::int) % 10 = 0;

-- Sixty self-practice runs per student (270,000 rows).
INSERT INTO lms_attempts
    (id, tenant_id, quiz_id, quiz_version_id, student_id, status, answers, score, max_score, percent, passed,
     started_at, submitted_at, updated_at, class_id, mode, submitted_count, total_questions, policy_snapshot)
SELECT format('season-practice-%s-%s', right(s.id, 5), n), s.tenant_id,
       format('seed-quiz-%s', right(s.tenant_id, 2)), format('seed-qver-%s', right(s.tenant_id, 2)), s.id, 'graded', '{}'::jsonb,
       work.score, 10, work.score * 10, work.score >= 5, work.at - interval '12 minutes', work.at, work.at,
       s.academic_class_id, 'training', 10, 10, '{"part": 1}'::jsonb
FROM lms_students s
CROSS JOIN generate_series(1, 60) AS run(n)
CROSS JOIN LATERAL (
    SELECT 3 + (right(s.id, 5)::int + n * 5) % 8 AS score,
           date_trunc('day', now()) - (n * 1.8 || ' days')::interval
               + ((right(s.id, 5)::int * 13) % 700 || ' minutes')::interval AS at
) work
WHERE s.id LIKE 'seed-lms-student-%'
ON CONFLICT (id) DO NOTHING;

COMMIT;

ANALYZE lms_students;
ANALYZE lms_assignments;
ANALYZE lms_attempts;
ANALYZE attempt_answers;

SELECT 'season_assignment_attempts' AS table_name, count(*) FROM lms_attempts WHERE id LIKE 'att-%'
UNION ALL SELECT 'season_practice_attempts', count(*) FROM lms_attempts WHERE id LIKE 'season-practice-%';
