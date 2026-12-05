---
title: "Quiz attempt events live only in MongoDB, one per environment; the old Postgres table is dropped; quiz content and everything else stays in Postgres"
author: Vuong
date: 2026-12-05
branch: chore/drop-pg-attempt-events
id: l-2bb7a0a7
scope: repo
status: active
replaces: l-1647b9cf
src: agent
touches:
  - src/main/resources/db/migration/postgres/V214__drop_attempt_events.sql
  - ops/docker/compose.yml
  - ops/backup/backup.sh
---

## Decided
Owner's call on 03/12/2026: only the attempt event log moves to MongoDB, to keep Postgres from growing with it (production Postgres was 76 MB, the event table the largest at 10 MB for 194 attempts, about 52 KB per attempt, during a pilot). Nothing reads the events back, so they are best effort: a MongoDB outage is logged and the student's save or hand-in still succeeds. Each stack (staging, production) has its own MongoDB.
On 05/12/2026 the owner asked to stop keeping the data in Postgres. Before the drop: production Postgres had 23 210 rows, newest 03/12 01:44 UTC (before the MongoDB deploy), all imported into MongoDB on 03/12 with matching counts; staging had 0. The table is dropped by a migration and the one-off import script is deleted with it. The rows are still in the pre-deploy Postgres dump that deploy.sh takes.

## Tried and ruled out
- Moving quizzes, questions or published packages to MongoDB: small, already JSON columns, joined with assignments and protected by per-tenant row security that MongoDB does not have.
- One MongoDB shared by staging and production: staging tests would write into what real students use, and user and school ids differ.
- PgBouncer or PgCat: one backend instance with its own pool has no need; session-level advisory locks and the session-level tenant setting are unsafe under transaction pooling.
- Spring Data MongoDB: only the driver is used, so the 200 JPA repositories are not rescanned.

## Watch out
- Migrations must stay gap-free (FlywayMigrationAppendOnlyContractTest): two open PRs that each add the next number collide, and the one merged second must be renumbered.
- The MongoDB password sits unescaped in the connection URI: letters and digits only.
- Indexes (the 180-day expiry among them) are created once at startup; if MongoDB is down then, they are missing until the next restart.

In the code:
- `AttemptEventRecorder`, collection `attempt_events`, `erg.lms.attempt-events.retention-days`
- `V214__drop_attempt_events.sql`
- `ops/docker/compose.yml` (service `mongo`), `compose.native.yml` (`SPRING_MONGODB_URI`), `deploy.sh` (`MONGO_PASSWORD`), `ops/backup/backup.sh`
