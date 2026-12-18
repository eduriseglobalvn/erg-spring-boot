---
title: "The hacking game uses simple rules: right answer, open one of three boxes, hack by guessing a password"
author: Vuong
date: 2026-12-18
branch: claude/game
cost: { minutes: 60, tokens: 1831258 }
id: l-1b6af8c7
scope: repo
status: active
replaces: l-8e398ce5
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/lms/internal/game/Firewall.java
  - src/test/java/com/erg/ergspringboot/lms/internal/game/GameRoomCrowdTest.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameEngine.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameModel.java
---

## Decided
The owner played the "Tường Lửa" rules (three doors, holes, store, recover, class server) on 18/12/2026 and rejected them: nobody could understand the rules. The game now works like the well-known answer-then-pick-a-box hacking quiz games: a right answer pays coins, then the student opens one of three boxes (coins, double, triple, hack command, empty). A hack command lets them pick a classmate and guess that classmate's password among three words; a right guess moves 25% of the victim's coins. Each student picks a password in the lobby. One currency (xu), most coins wins. The name Tường Lửa and the LMS question card stay.

## Tried and ruled out
- The firewall rules with four actions per turn (decode, patch, hack, store), doors locked by solved questions, holes from wrong answers and a last-two-minutes class server. Too many rules to explain to a class; removed from both repos.
- Two currencies (stars that cannot be stolen plus coins). Dropped: one number is easier to read.
- Pair and team modes for this game. Dropped with the firewall rules; the game is solo.

## Watch out
- Keep new rules for this game explainable in four short lines on the lobby screen. If a rule needs a table, it is too much.
- Do not copy another game's name, art or wording; only the mechanics are shared.

In the code: FE `src/features/games/hack/screens/loot-flow.tsx`, `hack-room.tsx`, `room-state.ts`; BE `GameEngine.pick/hackTarget/hackGuess/password`, `GameBalance.PASSWORDS`.
