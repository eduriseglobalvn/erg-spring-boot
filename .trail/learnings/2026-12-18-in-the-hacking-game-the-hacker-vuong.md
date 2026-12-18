---
title: "In the hacking game the hacker picks whom to hack among the five richest, and teammates are never targets"
author: Vuong
date: 2026-12-18
branch: claude/game
id: l-7d21180e
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameEngine.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameModel.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameRoomManager.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameViews.java
  - src/main/resources/games/HACK.json
  - src/test/java/com/erg/ergspringboot/lms/internal/game/GameEngineTest.java
---

## Decided
- The owner asked (18/12/2026) how the game holds up with 50 students. A random victim meant each student was rarely hacked and nobody could go after the leader, so the hacker now picks from the 5 richest other players (no screen when only one is possible).
- Team mode (groups of 4, 5, 6) adds coins up per team; teammates never show up as targets. The teacher picks solo or team in the lobby, not in the settings step.
- The feed sends at most 2 items a second; when more are queued it sends the newest plus "+N tin khác" and drops the rest, so it never runs behind with 50 players.
- The leaderboard always carries the player's own rank; the screen shows top 5 (top 3 on phones) then "… name (bạn)".

## Watch out
- A 50-socket load test was never run.

In the code: GameEngine.HACK_CHOICES, GameEngine.hackAim, Screen.HACK_TARGET, socket message hack.aim -> hack.aimed, GameViews.teamTotals, HACK.json modes TEAM sizes.
