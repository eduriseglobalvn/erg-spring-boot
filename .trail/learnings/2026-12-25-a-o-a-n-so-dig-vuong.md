---
title: "Đảo Ẩn Số (DIG): every player digs a beach of their own and hidden crabs never leave the server"
author: Vuong
date: 2026-12-25
branch: claude/mine-sweep-game-13027f
cost: { minutes: 1, tokens: 1724 }
id: l-c4c57295
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/lms/internal/game/DigEngine.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameRoomManager.java
  - src/main/resources/games/DIG.json
---

## Decided
- The game is ERG's own take on the classic uncover-a-grid genre. The project owner linked a YouTube video (title 'Dò Mìn, Nhưng Chính Bạn Là Quả Mìn') as a reference; the agent could only read its title, not watch it, so nothing of it was used. Mines are crabs under the sand ('cua kẹp'), fit for primary school.
- Every player has a beach of their own and the class is ranked by points; nobody is ever out: a crab costs 50 points and the player digs on. A right answer of an ordinary round (round.request kind SPADE) gives 3 spades, a dig costs one however far it spreads, flags are free. Beaches: 8x8 with 8 crabs, 10x10 with 15, 12x12 with 24 and two more each time up to 34.
- These rules are the agent's proposal, written in erg-spring-boot#310; the owner had not approved them on 25/12/2026.

## Tried and ruled out
- Carrying the beach inside room.state (as the unmerged SEA branch does with a new GameViews.state parameter): not done, because three other open PRs change the same lines. DigEngine's view goes in a message of its own, 'dig', sent right after every room.state (GameRoomManager.digTell).

## Watch out
- Beach.hidden is null until the first dig: the crabs are placed then, away from that square and its neighbours, which is what makes the first dig safe. DigEngine.view must never put hidden in the map; DigEngineTest checks every message a player got.
- games/DIG.json declares a progress of zero only so the host gets the players message. DigEngine.report writes the points into Player.value and the number of the beach into Player.lives, because the shared teacher screens read those two fields.
