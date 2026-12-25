---
title: "The hacking game is now typing short made-up commands to break a server, with a block code against attacks"
author: Vuong
date: 2026-12-25
branch: feat/hack-server-attack
cost: { minutes: 1, tokens: 4007 }
id: l-273e9f10
scope: repo
status: active
replaces: l-1b6af8c7
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameRoomManager.java
---

## Decided
- The owner asked for a game that feels like attacking a server by typing, so the three boxes and the password guess are gone. A right answer unlocks a short command, typing it breaks one of three layers, the third pays a random pack and gives one attack on a classmate. The victim has ten seconds to type a block code. The rules themselves were proposed by the agent and the owner had not answered yet on 25/12/2026.
- Commands, machines and codes are invented words, never real tools or syntax, because the players are children.
- A typo costs nothing, because slow typists must still be able to win by answering.
- The class picks among up to four of the richest machines; teammates are still never targets.

## Tried and ruled out
- Writing each room's messages after releasing its lock without any order. A question or a "blocked" message was overtaken by a newer one, the browser threw it away as old, and a student sat in front of an empty terminal. Now each connection has its own queue, written by one thread at a time. One queue for the whole room was tried too and dropped: a single sleeping laptop would have frozen the class.
- Letting the alarm keep every key. A student answering a question when it came up had a stray digit in front of the block code, so the block failed.

## Watch out
- Every game shares the ordered sending; do not go back to sending a private list after the lock.
- Keep the rules explainable in four short lines on the lobby screen.
- Never played by a real class or on a 4 GB school computer.

In the code: BE `HackEngine`, `GameRoomManager.flush`, socket message `hack.type`; FE `hack/ui/hack-terminal.tsx`.
