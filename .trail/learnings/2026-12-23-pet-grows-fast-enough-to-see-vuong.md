---
title: "PET grows fast enough to see: stage 2 after about 3 good hand-ins, self-study gives EXP with a daily cap, a gem every 7th streak day"
author: Vuong
date: 2026-12-23
branch: feat/pet-progress-round2
id: l-b3aaf580
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/PetEngine.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentPetService.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentWalletService.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/WalletEngine.java
  - src/test/java/com/erg/ergspringboot/elearning/internal/engagement/PetEngineTest.java
  - src/test/java/com/erg/ergspringboot/elearning/internal/engagement/WalletEngineTest.java
---

## Decided
- Owner 24/12/2026: students saw no change after studying, so the PET must visibly grow. Stage thresholds went from 0/200/600/1400/2800/5000 to 0/50/150/400/900/1800 EXP: stage 2 after 2-3 good hand-ins, stage 3 in about a week, stage 6 in about a term.
- Self-study now grows a hatched PET: 1 EXP a correct answer, at most 10 EXP a local day (half a perfect hand-in), so it helps but cannot replace assigned work.
- A gem at every 7th day of a streak (7, 14, 21...). Before, only reaching 7 paid, so a long streak earned less than breaking it and starting again.

## Tried and ruled out
- Raising EXP per hand-in instead of lowering thresholds: the ledger's old rows would stay at the old scale, and a PET already hatched would not move.
- A per-run cap for self-study EXP: a student could run many parts in one day and skip assigned work.

## Watch out
- Lower thresholds raise the stage of PETs already hatched at the next read; stage is computed from growth, nothing is stored.
- Unpaid streak rows of 14, 21... inside the wallet's window are paid once after deploy (they were never paid before, so nothing is paid twice).
- The web keeps a copy of the thresholds and caps (pet-model.ts); change both.

In the code: PetEngine.STAGE_FROM, PetEngine.PRACTICE_EXP_PER_DAY, PetEngine.run (practiceExp), WalletEngine.streakGems, StudentWalletService streak query.
