---
title: A new service the backend needs at startup must be started before the deploy switches the backend
author: Vuong
date: 2026-12-03
branch: fix/deploy-start-mongo-first
id: l-59b6b058
scope: repo
status: active
src: agent
touches:
  - ops/docker/deploy.sh
---

## Decided
On 03/12/2026 the first staging deploy with MongoDB started the new backend about a minute before the mongo container existed. The deploy creates new compose services only after the backend switch, so the backend could not resolve the host "mongo" and skipped the work it does once at startup (creating the attempt_events TTL index). The deploy now starts mongo right before the backend switch. Any future service the backend reaches at startup needs the same line.

## Tried and ruled out
Restarting the staging backend to make it create the indexes: not needed. The two indexes were created by hand with mongosh, using the same specification the backend uses, so the backend finds them already there on its next start.

## Watch out
- Adding a container changes the memory budget: a CI test caps the sum of every mem_limit at 12 800 MiB for the 16 GB host. Mongo got 512m by taking 512m from Postgres, whose biggest write table moved out.
- The server env files override the compose defaults: staging pins POSTGRES_CONTAINER_MEMORY=2g, and production may still pin 5g.
- A deploy run that fails with "websocket: bad handshake" never reached the server. It was a one-off Cloudflare tunnel blip; rerunning the job fixed it.

In the code: ops/docker/deploy.sh (`$C up -d --no-recreate mongo` before `$C up -d --no-deps backend`); PostgresPerformanceDockerConfigTest.productionContainerLimitsFitTheSixteenGigabyteHost; AttemptEventRecorder.ensureIndexes (receivedAt TTL 180 days, attemptId+createdAt).
