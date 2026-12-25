---
title: Phố Tri Thức is turn-based and the server keeps every rule of a table
author: Vuong
date: 2026-12-24
branch: feat/town-turns
id: l-54901d3b
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameDefinition.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameEngine.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameModel.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameRoomManager.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameViews.java
  - src/main/resources/games/TOWN.json
  - src/test/java/com/erg/ergspringboot/lms/internal/game/ClimbRoomTest.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/TownEngine.java
---

The owner (25 Dec 2026) asked for: a choice of building when buying, upgrades only when the player lands on their own square, buying a rival's square, and a rent discount of 5-10% for a right answer instead of half. So TownEngine no longer has upgrade(): after RESULT the player whose turn it is gets phase DEAL (TownDeals, 12 s, message town.deal {level}) when their answer was right. BUILD: level 0 on a free square declines and sends it to auction; letting the time run out builds one step. TAKEOVER (plots only, not bus stops): twice the square's worth, all of it to the owner. Rent discount: 5% for single_choice/true_false, 10% for any other kind. START_CASH 1500, SALARY 200. The tests still count from 800: TownEngineTest.room() sets it. pay/own/event moved to TownTable because TownEngine was at the 600-line limit of ClassSizeRatchetTest.

## Decided
- The first version (every player rolled at once, the browsers of a table synced plots and rent between them) was rejected by the project owner on 24 Dec 2026: "just rolling and walking, no turns". The game is now turn-based at tables of 4 (3 when the class does not divide), no solo mode.
- The server keeps the whole table: whose turn, the dice, money, who owns which square, the auction. A client only sends what the player wants (`town.roll`, `town.go`, `town.answer`, `town.bid`, ...). This also closes the cheating hole of the first version (erg-system#420).
- One question per turn is asked to the whole table; only the answer of the player whose turn it is decides the square, every right answer charges that player's PET energy.
- The PET is a look only (`town.pet` is passed on to the table, never read by a rule): every player has the same three skills, paid with energy.
- An auction ends at most 30 seconds after it started, whatever the bids: in a self-played match the bots kept one auction alive with 150 bids while the others waited.

## Tried and ruled out
- Scoring by a `progress.live` flag on the shared engine (first version): removed, the table engine writes each player's `value` and `score` itself.

## Watch out
- The order of the 32 squares and of the 8 cards is duplicated in the frontend (`town-board.ts`); change both together.
- Deadlines are on the game clock (`now - room.clockZero`), which stands still while the room is paused.

In the code: `lms/internal/game/TownEngine.java` (the rules), `TownTable.java` (state, rent, worth, what clients get), `TownBoard.java`, `games/TOWN.json` (`"turns": true`), `GameRoomManager.sendTables`.
