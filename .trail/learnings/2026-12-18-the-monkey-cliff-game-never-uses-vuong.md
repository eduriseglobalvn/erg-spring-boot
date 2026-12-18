---
title: The monkey cliff game never uses the word đu in anything players see
author: Vuong
date: 2026-12-18
branch: claude/game
cost: { minutes: 99, tokens: 3329274 }
id: l-6a012ec5
scope: repo
status: active
src: agent
touches:
  - src/test/java/com/erg/ergspringboot/lms/internal/game/ClimbRoomTest.java
  - src/main/resources/games/SWING.json
---

## Decided
The monkey cliff game (code name swing) is called "Vượt vách". The owner said the word "đu" is sensitive in Vietnamese, so no player-facing text uses it: the momentum control is "Lấy đà", movement is "leo"/"vượt".

## Watch out
The code name `swing` and type SWING stay (not shown to users). New copy, logos and artifact boards must not say "Đu".

In the code: src/features/games/teacher/game-catalog.ts, swing/student/swing-screens.tsx, scripts/game-art/swing/logo.py (default text VƯỢT VÁCH).
