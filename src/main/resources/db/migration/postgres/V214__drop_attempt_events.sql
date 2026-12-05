-- V214: attempt events live in MongoDB since 03/12/2026 (AttemptEventRecorder, collection attempt_events); nothing reads or
-- writes this table any more. Owner decision 05/12/2026: drop it. Checked on 05/12 before writing this: production had
-- 23 210 rows, newest 03/12 01:44 UTC (before the MongoDB deploy), all imported into MongoDB on 03/12 with matching counts;
-- staging had 0 rows. No view or foreign key points at the table. No CASCADE, so an unexpected dependent fails the deploy.
DROP TABLE IF EXISTS attempt_events;
