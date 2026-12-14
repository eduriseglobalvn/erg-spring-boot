---
title: "Rank resets by hand each học kỳ, then 5 placement games decide the new tier"
author: Vuong
date: 2026-12-14
branch: fix/bug-099-100-rank-be
id: l-8e35fcf8
scope: repo
status: active
src: agent
---

## Decided
- A season is one học kỳ. The admin sets the reset date by hand; there is no automatic reset on a fixed date.
- After a reset every student plays 5 placement games, starting from the same tier and division with 0 XP.
  - A game is won when the submission scores at least 80% correct answers.
  - Outcome by wins: 5 → up 1 tier; 4 → hold; 2–3 → down 1; 0–1 → down 2.
  - If the tier changes, the student lands at division 4 with 0 XP.
  - Reasoning (the user's words): it works like LoL, where a reset mostly drops you or at best holds you.
- Events multiply XP gains inside [startsAt, endsAt). Multiplier 1 means the event is an announcement only.

## Tried and ruled out
- Automatic reset at the start of each school year (the old "drop 1 tier" rule): replaced by the admin-set date plus placement.
- A win measured by points ≥ 8 (as in the promotion series): the user chose ≥ 80% correct instead.

## Watch out
- A season that starts at a reset has the key "yyyy-MM-dd". A school-year season keeps "yyyy-yyyy".
- A reset date cannot be 1/9.
- PLACEMENT_WIN, PLACEMENT_LOSS and PLACEMENT ledger reasons all carry delta 0.

In the code: RankEngine (Placement, Boost, placed(), multiplier(), seasonStart()), RankSeasons, RankSettingsService, V237__rank_resets_events_placement.sql.
