---
title: "The PET counts only the first hand-in of each assignment, so the new hatch and EXP rules ignore practice redos"
author: Vuong
date: 2026-12-10
branch: claude/game
id: l-2bdcdd7a
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/PetEngine.java
---

## Decided
- Owner, 11/12/2026: a common egg hatches after 10 hand-ins scoring above 8/10; a hatched PET gains score x 2 EXP per hand-in, stages at 0/200/600/1400/2800/5000. Streak days are still recorded but give nothing; a missed assignment no longer cools the egg.
- Both rules read the same facts as the rank, which keep only the first submitted attempt per assignment, and the PET ledger is final. So redoing a practice assignment adds nothing to the PET.
- Only the four common species (cu, meo, tho, shiba) can be chosen; rarer ones wait for eggs with a rarity.

## Tried and ruled out
- Crediting the score increase of a redo: needs a ledger keyed by attempt, not by assignment. Deferred to the coin-wallet round, which needs the same thing.
- Rescaling egg warmth in the migration: staging already had the bar at 10 steps, so warmth stays as it is.

## Watch out
- An egg already at or past 10 (older rules) hatches on its next hand-in whatever the score.
- The migration cannot be reversed: 10 old species have no 3D counterpart and are cleared so the student picks again; choosing then keeps the old name.
- The GraphQL description of the species field still lists the old keys; changing it moves the schema checksum and the frontend contract.

In the code: PetEngine (HATCH, GOOD_ABOVE, exp, STARTER), StudentPetService.choose, V232__pet_3d_species_and_exp.sql, StudentRankService.FACTS.
