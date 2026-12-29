---
title: Ending an assignment cuts running attempts; a shorter deadline does not
author: Ngoc
date: 2026-12-29
branch: feat/end-assignment-now
id: l-2fc66048
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/common/request/quiz/AssignmentRequests.java
  - src/main/java/com/erg/ergspringboot/lms/internal/attempt/AttemptDeadlinePolicy.java
  - src/main/java/com/erg/ergspringboot/lms/internal/attempt/LmsAttemptUseCase.java
  - src/main/java/com/erg/ergspringboot/lms/internal/core/LmsAssignmentCommandService.java
  - src/main/java/com/erg/ergspringboot/lms/persistence/AttemptExpiryRepository.java
---

## Decided
- The owner chose (29/12/2026) that the teacher's end button stops running attempts and grades them. A plain earlier due date still never cuts a running attempt, so ending is its own flag (endNow) on the assignment update.
- Ending rewrites the frozen deadline of the running attempts to the end time. The student's open screen then hands in by itself with every answer it holds, and the expiry sweep collects the ones that are offline.
- An attempt the teacher cut short is not late: the student was still in time, and late costs XP.

## Tried and ruled out
- Closing the attempts inside the teacher's request: it grades only the saved draft, so answers of the last seconds are lost, and it races with autosave on the version column.

## Watch out
- The backend must be deployed before the frontend. An older backend ignores the unknown flag and still answers success; the frontend therefore also sends the due date.
