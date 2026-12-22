---
title: Rank ladder gains Lục bảo (lb) and Đại cao thủ; old Kim cương moves to lb
author: Vuong
date: 2026-12-22
branch: feat/rank-emerald-grandmaster
id: l-a77b3ba6
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/RankEngine.java
---

## Decided
- Owner, erg-system#296: ladder go..bk, lb (2200 XP a division), kc (now 3000), ct. The series keeps applying from bk up, now bk, lb, kc. Đại cao thủ is a ct student in seat 11-50 of school + grade (RankSeats), Thách đấu stays 1-10.
- Owner, 22/12/2026: V246 moves every kc student to lb at the same division and then one step up (kc4->lb3, kc3->lb2, kc2->lb1, kc1->kc4), XP kept, any series ended. The written XP ledger keeps tier_key 'kc'; only unseen moves are renamed.
- Earned Kim cương frames and a chosen frame stay; the Lục bảo frame opens too.
- Seats on the "CLASS" board are those of the school + grade, not of the class (before, the class's top 10 Cao thủ showed Thách đấu).

## Watch out
The series replay (RankSeriesService) anchors ledger rows by tier, so a series begun as kc before V246 cannot be replayed; it is left as it is.
