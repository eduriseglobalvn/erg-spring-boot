---
title: "Retries and repeated self-study parts earn 90% XP only when they beat the best score, and the rank ledger is rebuilt by wiping it and bumping the replay marker"
author: Vuong
date: 2026-12-10
branch: fix/rank-xp-rules
id: l-904d7280
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/RankEngine.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentRankJob.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentRankReader.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentRankService.java
  - src/test/java/com/erg/ergspringboot/elearning/internal/engagement/RankEngineTest.java
  - src/test/java/com/erg/ergspringboot/elearning/internal/engagement/StudentRankIntegrationTest.java
---

## Decided
- Owner 10/12/2026: a "làm lại" of a training assignment earns the XP of a new hand-in x 0.9 (no PET bonus, never below 0, not a series game). To stop farming, only a retry whose score beats the best earlier hand-in of that assignment counts; every such retry counts, so a REDO row is keyed by its attempt.
- Self-study ("Tự ôn") earns (accuracy 50 + on time 10 + speed up to 15) x correct/total for a part; a part done again earns 90% and only when its percent beats that part's best. Daily cap 1000 stays.
- Below Bạch kim a full division I promotes at once (leftover XP carries, new-tier shield); bk, kc keep the 2-of-3 series.
- Rules changes are applied to stored ranks the V218/V221/V222 way: a migration wipes the ledger tables and StudentRankJob.REPLAY is bumped, so the job rebuilds every tenant.

## Tried and ruled out
- Charging only the improvement (new XP minus best XP) for a retry: simpler anti-farm but not what the owner asked ("như 1 lần nộp mới x0.9").

## Watch out
- Step-farming is bounded, not zero: scoring 1/10, 2/10, ... 10/10 earns a retry each time. Tighten to "improvement only" if the owner asks.
- A replay re-creates promotion moves; append() only drops the manual frame choice when a promotion unlocked a frame never reached before, otherwise every rebuild would reset frame choices.

In the code: RankEngine.retryXp/practiceXp/move (SERIES_FROM), StudentRankService.REDOS/PRACTICES/factKey, V226__student_rank_xp_retry_rules.sql (attempt_id + unique index), StudentRankJob.REPLAY = "xp-v5".
