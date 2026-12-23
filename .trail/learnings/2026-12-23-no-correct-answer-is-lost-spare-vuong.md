---
title: "No correct answer is lost: spare answers pour through the bought eggs, then a bank of 100"
author: Vuong
date: 2026-12-23
branch: fix/pet-eggs-outfits-round1
id: l-a99bdaca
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
---

## Decided
- Owner, 24/12/2026: a student's correct answers must never vanish. What the companion's egg cannot take pours into the bought eggs (the chosen one first, then oldest), and what no egg can take waits in a bank for the next bought egg.
- Eggs follow each other without a tap: the first egg still not full becomes the incubating one. "Ấp quả này trước" only changes the order.

## Tried and ruled out
- Keeping "only the incubating egg fills": a full egg or no chosen egg swallowed every answer, and students thought incubating was broken.
- A bank without a cap: a long-time student would hatch several eggs the moment they buy them. The cap is my choice (100, one legendary egg), not the owner's.

## Watch out
- Opening a full egg still needs a free PET place (two PETs at most); that rule was not changed.

In the code: PetEngine.fill, BANK_MAX; StudentPetService.pour (called from append, addEgg, openEgg); student_pet.answer_bank (V249); StudentPet.answerBank in GraphQL.
