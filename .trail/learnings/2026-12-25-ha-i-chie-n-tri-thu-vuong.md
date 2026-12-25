---
title: "Hải Chiến Tri Thức: both players of a pair play a turn at once and hidden ships never leave the server"
author: Vuong
date: 2026-12-25
branch: claude/sea-battle-game-d827aa
cost: { minutes: 110, tokens: 978078 }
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
- The owner, after playing the first version: students place and turn their own ships, dragged up from the bottom of the screen.
- Rooms of 2, 3, 4 or 5 are free for all ("mạnh ai nấy bắn"), no teams. The sea grows by one square a side for every player over two.
- An odd class gets one bigger room, and it must say so openly from the start ("Báo rõ là nhóm 3"), with the names. The first version had a ring of three where nobody noticed it.
- Whoever hits sends their PET to cheer, then to tease the one who was hit.
- The look the owner wants is a real sea and detailed ships. It is our own art; nothing of the commercial game is copied.
- Only two seas are drawn in 3D however many play (yours and the one you aim at); the others are small cards. That keeps it light enough for 4 GB machines.

## Tried and ruled out
- 20 seconds to answer: too short for typed and drag questions, so it is 30. The turn ends early once everybody present has answered.
- Pairs only, ships placed by the server, and a ring of three (A shoots B, B shoots C): refused by the owner.

## Watch out
- A player is only ever sent their own ships, the squares shot, and the ships already sunk. Adding a field to the view of the target can leak a fleet: a test checks it.
- A question that ran out of time stays open and comes back next turn, so a student cannot skip a hard one by waiting.

In the code: `lms/internal/game/SeaEngine.java` (rules and view), `games/SEA.json`, `GameRoomManager.seaStep`. `games/SEA.json` declares a progress of zero only so the host gets the players list.
- Every drop is sent to the server with random places for the missing ships, so when the 60 seconds are over the ships already placed stay.
- In a browser that draws 3D on the processor the clocks look wrong by many seconds: the page was blocked, the server is right. Test with the real graphics card.

In the code: SeaEngine.java and games/SEA.json here; src/features/games/sea in the frontend repo.
