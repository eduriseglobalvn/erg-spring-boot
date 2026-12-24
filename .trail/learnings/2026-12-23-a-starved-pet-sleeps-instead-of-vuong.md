---
title: A starved PET sleeps instead of leaving; a hand-in after 7 days away brings an egg; hatched species are kept for the collection
author: Vuong
date: 2026-12-23
branch: feat/pet-collection-round4
id: l-e536f915
scope: repo
status: active
src: agent
touches:
  - contracts/graphql/schema.graphqls.sha256
  - src/main/java/com/erg/ergspringboot/common/response/elearning/StudentEngagementResponses.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/PetEngine.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentPetService.java
  - src/main/resources/graphql/modules/20-elearning.graphqls
  - src/main/resources/graphql/schema.graphqls
  - src/test/java/com/erg/ergspringboot/elearning/internal/engagement/PetEngineTest.java
  - src/test/java/com/erg/ergspringboot/elearning/internal/engagement/StudentRankIntegrationTest.java
---

## Decided
- Owner 24/12/2026: a student who came back after a break found the PET gone and quit. Now a PET at 0% for 3 days sleeps (no bonus, it stays), and the next assignment hand-in wakes it at 50% fullness.
- Comeback gift: the first hand-in 7 or more days after the last one puts a free random egg in a free slot, at most 2 a season, so staying away on purpose does not pay.
- Collection: every species a student hatches is kept in its own table, also after the PET is released. The backfill only knows the companion, the resting PET and the PET that left last.

## Tried and ruled out
- Keeping the leaving rule with a longer delay: the loss is what drives students away, not its timing.
- Deriving the collection from the PET rows: a release or a swap forgets the species.

## Watch out
- With the three egg slots full the gift is skipped, not queued.
- PETs that left before this change stay gone; the old "left" notice still shows once for them.

In the code: PetEngine.SLEEP_AFTER_DAYS, WAKE_FULLNESS, comeback; StudentPetService.append, gift, collect; V250 student_pet_species; ledger kind GIFT.
