---
title: A rank replay only appends missing facts; it never folds the season again under new rules
author: Vuong
date: 2026-12-17
branch: fix/rank-rules-drop
id: l-03c099ab
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentRankJob.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentRankService.java
  - src/test/java/com/erg/ergspringboot/elearning/internal/engagement/StudentRankIntegrationTest.java
---

## Decided
After a rules change, stored ranks are converted once by a migration (like V239 scaling XP per tier). The deploy replay must only append facts not yet written. It must not re-fold the whole season and overwrite the rank.

## Tried and ruled out
Folding the season again under the new bars during the replay and logging the difference as a "RULES" change. Under the V2 bars it moved students down (Sắt 2 · 172 XP -> Sắt 4 · 33 XP, shown to them as "Điều chỉnh do đổi luật -10"), because the fold ignores the conversion the migration made.

## Watch out
The replay marker is only set when every student succeeds, so a replay can run again every 15 minutes. Anything it does must be safe to repeat.

In the code: StudentRankJob (REPLAY marker, recompute), V239__rank_xp_rules_v2.sql, V240__rank_undo_rules_after_v2.sql.
