---
title: Self-practice shows the same topic number as assignment names
author: Ngoc
date: 2026-12-25
branch: feat/self-practice-topic-number
id: l-347e343a
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentRankReader.java
  - src/main/java/com/erg/ergspringboot/lms/internal/core/AssignmentReassignNaming.java
---

## Decided
Students compare Tự ôn with their assignments, so both must show the same Chủ đề N. The backend returns the number in the self-practice catalog, counted by the rule assignment names use: the topic's place among the non-archived topics of its Module. A topic hidden from Tự ôn keeps its place.

## Tried and ruled out
Counting positions in the frontend: hidden topics are not in its list, so every number after one would shift.

## Watch out
The rule lives in two queries; change both together. Assignment names are stored when given, so reordering topics later leaves old names with the old number. Deploy the backend before the frontend, which asks for the new field.

In the code: topicNumber in StudentRankReader.selfPracticeCatalog, AssignmentReassignNaming.base
