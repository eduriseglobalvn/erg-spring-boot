---
title: "PET eggs follow the design board: rarity sets how many correct answers hatch them, and self-study counts"
author: Vuong
date: 2026-12-16
branch: feat/pet-eggs
id: l-5dcccc64
scope: repo
status: active
replaces: l-2bdcdd7a
src: agent
touches:
  - contracts/graphql/schema.graphqls.sha256
  - src/main/java/com/erg/ergspringboot/common/response/elearning/StudentEngagementResponses.java
  - src/main/java/com/erg/ergspringboot/controller/elearning/graphql/StudentEngagementGraphQlController.java
  - src/main/java/com/erg/ergspringboot/elearning/StudentTierOperations.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/PetEngine.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentPetService.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentRankService.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentWalletService.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/WalletEngine.java
  - src/main/resources/graphql/modules/20-elearning.graphqls
---

## Decided
- Owner, 16/12/2026 ("Làm theo thiết kế"): eggs have an element and a rarity; they hatch after 30/45/60/100 correct answers, a random egg rolls 60/28/10/2, a legendary one is never sold. This replaces the units rule (50 units, +5 a day) and the older 10-hand-ins rule. Hatched PETs still gain score x 2 EXP from first hand-ins, stages 0/200/600/1400/2800/5000.
- Correct answers come from an assignment's first hand-in and from the first run of each self-study part, so a student without assignments can still hatch an egg. Redos add nothing, else one quiz could be repeated to hatch everything.
- The very first egg keeps no rarity: 30 answers, then the free pick of a starter.
- A second PET rests: frozen, no hunger, no growth, no rank bonus. When the companion leaves, the resting PET comes back, else the student's own egg, else a free random egg.
- Hunger starts only after the student has chosen the hatched PET, because a backfill can hatch an egg days in the past and the PET would leave before anyone saw it.

## Tried and ruled out
- Putting every egg, the current one included, in one table: the rank bonus and the ledger read the student's single PET row, so that row stayed and only bought eggs got a table.
- Trading eggs between classmates, legendary eggs from class goals or events: on the board, not built.

## Watch out
- The migration empties the ledger of first eggs that had not hatched and refills them on the next read; many of them hatch at once.
- A bought egg only fills once the companion has hatched, and only one egg fills at a time.

In the code: PetEngine (NEED, ODDS, ELEMENTS, weeklyEgg), StudentPetService (addEgg, incubateEgg, openEgg, swap, replaceLeft), WalletEngine.EGGS, V239__pet_eggs.sql.
