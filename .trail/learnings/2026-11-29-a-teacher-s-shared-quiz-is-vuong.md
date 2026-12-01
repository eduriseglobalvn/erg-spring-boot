---
title: "A teacher's shared quiz is visible and assignable to every teacher of the tenant, but only its owner may change it"
author: Vuong
date: 2026-11-29
branch: feat/quiz-sharing
id: l-87469568
scope: repo
status: active
src: agent
touches:
  - contracts/graphql/schema.graphqls.sha256
  - contracts/openapi/erg-openapi.json
  - contracts/openapi/erg-openapi.sha256
  - docs/architecture/api-inventory.md
  - src/main/java/com/erg/ergspringboot/common/request/quiz/QuizAuthoringRequests.java
  - src/main/java/com/erg/ergspringboot/common/response/lcms/LcmsWorkspaceResponses.java
  - src/main/java/com/erg/ergspringboot/common/response/quiz/QuizAuthoringResponses.java
  - src/main/java/com/erg/ergspringboot/controller/lcms/LcmsQuizAuthoringController.java
  - src/main/java/com/erg/ergspringboot/lcms/LcmsCommandPort.java
  - src/main/java/com/erg/ergspringboot/lcms/LcmsOperations.java
---

## Decided
- Sharing is one nullable `shared_at` on lms_quizzes (V201); null = private. No per-teacher or per-school lists: the whole tenant's teachers see it.
- Visibility and the "may this teacher assign it" check both accept `sharedAt is not null`; every write path (edit, delete, share/unshare) still goes through owner-only checks.
- The assignment ownership check runs only when an assignment is created, so unsharing never breaks work already given; learners play the pinned version and their package path does not check ownership.

## Watch out
- After an unshare, a non-owner teacher who assigned the quiz earlier gets 404 when previewing its package (requireVisibleToAuthor). Learners are unaffected.
- The workspace caches key on the viewer id; the share call evicts lcmsQuestionBankWorkspace and lcmsQuizWorkspace with allEntries.
- Took V201 because the timekeeping branch (PR #49, V201__timekeeping_request_form) had not merged; that branch must renumber to V202. Flyway outOfOrder is off and versions must be gap-free.

In the code: TeacherQuizOwnership.share/requireVisible, QuizRepository visibility predicates, QuizVersionRepository.countTeacherQuizzesNotOwnedBy, PUT /api/v1/lcms/quizzes/{quizId}/sharing.
