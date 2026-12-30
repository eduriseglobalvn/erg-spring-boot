---
title: POP rules v2: a question only in a bubble or at a golden chest, powers reset every round
author: Vuong
date: 2026-12-30
branch: feat/pop-rules-v2
id: l-7b3e9a41
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/lms/internal/game/PopEngine.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/PopViews.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/PopMaze.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/PracticePopMoves.java
  - src/main/resources/games/POP.json
---

## Decided
- The owner played the first version (30/12/2026) and said he could not understand the rules and it was boring. The rewrite keeps four rules a child can repeat: drop and run from the blinking squares, trap a rival +50, answer right to leave a rival's bubble +30, walk into a golden chest and answer right for a level.
- No question station any more. A question comes only to a player who cannot move anyway (in a bubble, at a chest), so it never interrupts running. Round kinds are RESPAWN and CHEST; the engine only watches Player.answered and Player.correct grow.
- A new round deals a new maze and puts everybody back at the starting powers; only the score stays. With the levels kept, three machine players at full reach flooded the whole 13x11 board from round 3 on.
- A right answer in a bubble pays only when a rival trapped the player and was paid for it (Pawn.owed). Otherwise standing on one's own balloon and answering was the fastest way to score, with no game left.
- No crate within START_REACH + 1 steps of a seat, so the first balloon dropped at a seat can always be escaped (there is a test for every layout).
- The numbers (90 s round, 50/30/10 points, 30 s to answer) are mine; the owner has not approved them.

## Tried and ruled out
- A station that asks questions before play (the first version, then 30 s/70 s by another session): players did not know why they were being asked, and a third of every round was not the game.
- A trapped player who just waits 8 s: nothing to do, and no reason for a question to exist.

## Watch out
- PopEngine.java sits a few lines under the 600-line class limit (ClassSizeRatchetTest); the views live in PopViews.java. The next rule goes in its own class.
- The frontend branch of the same name must reach dev together with this one: message names are the same, the table view (pawn fields, rules map, events c and n) is not.
- GameDevServer (test sources) now also serves the teacher's practice room, so /teacher/games/practice/POP works against it.
