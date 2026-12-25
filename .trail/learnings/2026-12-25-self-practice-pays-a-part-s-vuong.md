---
title: "Self-practice pays a part's XP at most twice a week again: the first 100% of a week is a second full payout"
author: Vuong
date: 2026-12-25
branch: feat/self-practice-two-full
id: l-176d69e8
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/RankEngine.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/RankTopicXp.java
  - src/test/java/com/erg/ergspringboot/elearning/internal/engagement/RankEngineTest.java
---

## Decided
The owner chose on 25/12/2026 that Tự ôn pays at most two times the XP of a part per week: the share of right answers, plus the full XP once at the first 100% of the week. It counts from Monday 28/12/2026 so that no week mixes two rules, and 23-27/12 is not paid back.

## Tried and ruled out
Paying only once a week (rank v4, 23/12). It came from the owner asking on 22/12 what we thought of self-practice having no 100% bonus, and that question was recorded as a decision. Students then saw 100% with 0 XP and reported it as a bug.

## Watch out
When the owner asks what we think of an XP rule, confirm the choice before changing it, because the ledger is never rewritten afterwards.
In the code: RankTopicXp.V5_START, reason PRACTICE_FULL.
