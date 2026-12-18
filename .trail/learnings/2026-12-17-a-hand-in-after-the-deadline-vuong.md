---
title: "A hand-in after the deadline sweep closed an empty attempt is graded, not answered with the stored zero"
author: Vuong
date: 2026-12-17
branch: fix/bug101-autoclosed-submit
id: l-41ef2c27
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/lms/internal/attempt/LmsAttemptUseCase.java
  - src/test/java/com/erg/ergspringboot/lms/LmsAttemptOwnershipAndGradingTest.java
---

## Decided
- When an attempt is already closed but was closed by the server holding no answer and the learner never handed in (no submit idempotency key), a hand-in that carries answers is graded normally and marked late. Before, the learner saw 0/1000 although they had answered every question (BUG-101).
- An attempt that already holds answers, or one the learner already handed in, still returns the stored result: no regrading.

## Tried and ruled out
- Question-id mismatch (package id equals runtimeQuestionId), answer shape ({choiceId}/{choiceIds} match) and score rounding: none of them produce 0/1000.

## Watch out
- The sweep (AttemptExpirySweepJob, every 5 min) and start() call autoClose, which grades only the server-side draft. If draft saves failed (the FE only saves when session.serverStarted, 5 s debounce), the draft is empty and autoClose stores 0.

In the code: LmsAttemptUseCase.submitOnce and closedBeforeAnyAnswer; tests in LmsAttemptOwnershipAndGradingTest.
