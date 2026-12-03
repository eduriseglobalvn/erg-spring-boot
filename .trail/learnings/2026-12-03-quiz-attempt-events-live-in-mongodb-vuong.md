---
title: "Quiz attempt events live in MongoDB, one per environment; quiz content and everything else stays in Postgres"
author: Vuong
date: 2026-12-03
branch: feat/attempt-events-mongodb
cost: { minutes: 68, tokens: 567570 }
id: l-1647b9cf
scope: repo
status: active
src: agent
touches:
  - ops/backup/backup.sh
  - ops/docker/.env.production.example
  - ops/docker/compose.native.yml
  - ops/docker/compose.yml
  - ops/docker/deploy.sh
  - ops/mongo/import-attempt-events.sh
  - pom.xml
  - scripts/deploy-secret-check.test.sh
---

## Decided
Owner's call on 03/12/2026: only the attempt event log moves to MongoDB, to keep Postgres from growing with it. Measured that day: production Postgres 76 MB in total, the event table the largest at 10 MB for 194 attempts (about 52 KB per attempt) during a pilot with a few classes. Nothing reads the events back, so they are best effort: a MongoDB outage is logged and the student's save or hand-in still succeeds. Each stack (staging, production) has its own MongoDB; the owner first wanted one shared store and dropped that.

## Tried and ruled out
- Moving quizzes, questions or published packages to MongoDB: they are small, already JSON columns, joined with assignments and protected by per-tenant row security that MongoDB does not have.
- One MongoDB shared by staging and production: staging tests would write into what real students use, and user and school ids differ between the two.
- PgBouncer or PgCat in front of Postgres: one backend instance with its own pool has no need; the job lock uses session-level advisory locks and the tenant setting has a session-level branch, both unsafe under transaction pooling.
- Spring Data MongoDB: only the driver is used, so the 200 JPA repositories are not rescanned and map keys containing dots need no converter setup.

## Watch out
- The old Postgres table is still there with the pilot's rows. Import them first, compare counts, then drop it in a later migration.
- The password sits unescaped in the connection URI: letters and digits only.
- Indexes (the 180-day expiry among them) are created once at startup; if MongoDB is down at that moment they are missing until the next restart.
- Not run against a real MongoDB before the PR: local Docker was off.

In the code:
- `AttemptEventRecorder`, collection `attempt_events`, `erg.lms.attempt-events.retention-days`
- `ops/docker/compose.yml` (service `mongo`), `compose.native.yml` (`SPRING_MONGODB_URI`), `deploy.sh` (`MONGO_PASSWORD`)
- `ops/mongo/import-attempt-events.sh`, `ops/backup/backup.sh`
- PR eduriseglobalvn/erg-spring-boot#89
