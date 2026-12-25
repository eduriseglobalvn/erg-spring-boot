---
title: "Hải Chiến Tri Thức: both players of a pair play a turn at once and hidden ships never leave the server"
author: Vuong
date: 2026-12-25
branch: claude/sea-battle-game-d827aa
cost: { minutes: 80, tokens: 774689 }
id: l-18fec679
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameModel.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameRoomManager.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameViews.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/SeaEngine.java
  - src/main/resources/games/SEA.json
  - src/test/java/com/erg/ergspringboot/lms/internal/game/SeaEngineTest.java
  - contracts/graphql/schema.graphqls.sha256
  - contracts/openapi/erg-openapi.json
  - contracts/openapi/erg-openapi.sha256
  - src/main/java/com/erg/ergspringboot/common/response/elearning/StudentEngagementResponses.java
---

## Decided
- The game is ERG's own take on the classic ships-on-a-grid genre. The project owner linked a commercial trailer as a quality reference only: no name, art, sound or layout of a commercial product may be used.
- A turn is played by the whole pair at once (answer, fire, look), so nobody waits for the other's turn. An odd class gets one ring of three; a player alone shoots a fleet of the server.
- Nobody is ever out: a fleet that is sunk is replaced at the next turn. The class is ranked player by player.
- These rules are the agent's proposal, written in the ticket; the owner had not approved them yet on 25/12/2026.

## Tried and ruled out
- 20 seconds to answer: too short for typed and drag questions, so it is 30. The turn ends early once everybody present has answered.

## Watch out
- A player is only ever sent their own ships, the squares shot, and the ships already sunk. Adding a field to the view of the target can leak a fleet: a test checks it.
- A question that ran out of time stays open and comes back next turn, so a student cannot skip a hard one by waiting.

In the code: `lms/internal/game/SeaEngine.java` (rules and view), `games/SEA.json`, `GameRoomManager.seaStep`. `games/SEA.json` declares a progress of zero only so the host gets the players list.
