---
title: "Coins come from the rank's own hand-in facts, start at 12/12/2026, and a redo pays only the extra correct answers"
author: Vuong
date: 2026-12-11
branch: feat/pet-wallet-shop
id: l-73c9eb3d
scope: repo
status: active
src: agent
touches:
  - contracts/graphql/schema.graphqls.sha256
  - src/main/java/com/erg/ergspringboot/common/response/elearning/StudentEngagementResponses.java
  - src/main/java/com/erg/ergspringboot/controller/elearning/graphql/StudentEngagementGraphQlController.java
  - src/main/java/com/erg/ergspringboot/elearning/StudentTierOperations.java
  - src/main/resources/graphql/modules/20-elearning.graphqls
  - src/main/resources/graphql/modules/40-mutation-social.graphqls
  - src/main/resources/graphql/schema.graphqls
  - src/test/java/com/erg/ergspringboot/elearning/internal/engagement/StudentRankIntegrationTest.java
  - src/test/resources/performance/graphql-performance-catalog.yaml
---

## Decided
- Owner, 11/12/2026: xu (coins) and ngọc (gems) for the PET shop. First hand-in: 2 per correct answer, +5 from 80% or +10 at 100% (not both), +3 before a due time. A training redo pays only 2 x (correct answers above the best hand-in before it). At most 100 xu a local day from hand-ins; streak 3 gives 10 xu, streak 7 gives 1 ngọc, outside the cap.
- "Nộp quá nhanh thì không có xu" uses the rank's rushed rule (too fast and below 8/10), no new threshold.
- Food for xu only adds fullness (like a seed); the PET still grows only from hand-in scores.
- Hand-ins before 00:00 12/12/2026 (VN) earn nothing so every student starts at 0; a redo of an assignment first handed in before that has no baseline and earns nothing.

## Tried and ruled out
- Counting only the first hand-in (as PET and rank LP do): the owner chose paying the improvement of redos.
- Food that adds EXP (design board price list): with 100 xu a day it would outgrow hand-ins 10 to 1.

## Watch out
- The wallet ledger is final and keyed by a stable id per hand-in; a row is written even at 0 xu (cap, rushed) so the hand-in is never paid later.
- Egg shop, several PETs and the 14-day streak egg are not built; they wait on owner decisions.

In the code: WalletEngine, StudentWalletService (COIN_START), V234__pet_wallet_shop.sql, ElearningQuery.myWallet, Mutation.buyPetItem / wearPetItems.
