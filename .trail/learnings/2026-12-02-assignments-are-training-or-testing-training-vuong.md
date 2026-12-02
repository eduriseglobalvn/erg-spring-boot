---
title: "Assignments are training or testing: training counts the best handed-in attempt, testing allows exactly one"
author: Vuong
date: 2026-12-02
branch: feat/assignment-kind
id: l-1ca664fb
scope: repo
status: active
replaces: l-746577d2
src: agent
touches:
  - contracts/graphql/schema.graphqls.sha256
  - contracts/openapi/erg-openapi.json
  - contracts/openapi/erg-openapi.sha256
  - docs/architecture/api-inventory.md
  - src/main/java/com/erg/ergspringboot/common/dto/lms/LmsRuntimeDtos.java
  - src/main/java/com/erg/ergspringboot/common/request/quiz/AssignmentRequests.java
  - src/main/java/com/erg/ergspringboot/common/response/elearning/StudentDashboardResponses.java
  - src/main/java/com/erg/ergspringboot/common/response/lms/LmsHomeworkWorkspaceResponses.java
  - src/main/java/com/erg/ergspringboot/config/persistence/JpaRegistrationCatalog.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/readmodel/StudentDashboardCards.java
---

## Decided
Owner rule 02/12/2026 replaces "score = latest handed-in". lms_assignments.kind is training (default) or testing; the assignment's kind, not the quiz package mode, decides attempts, feedback and the answer key.
- training: unlimited attempts (attemptLimit ignored), every handed-in attempt kept, best counts; GET /api/v1/lms/assignments/{id}/attempts/handed-in returns the log with best/latest marked (equal best: the newer one).
- testing: effectiveAttemptLimit 1; start returns the in-progress attempt instead of a new one; no new attempt after hand-in.
- Re-assigning a package to the same class makes a separate assignment, numbered by AssignmentReassignNaming ("… 1", "… 2").

## Tried and ruled out
The "reassign becomes another attempt on the old assignment" bug came from the frontend's deterministic idempotency key making create replay the old assignment; the server replay is correct for real retries and was kept.

## Watch out
In the code: Assignment.kindOf / effectiveAttemptLimit, AssignmentRecipientScope.LIST_COLUMNS must list every column (it maps to the entity), LmsAttemptLogOperations, migration V210. Class averages count each student's best training attempt.
