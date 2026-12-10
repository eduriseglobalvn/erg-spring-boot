---
title: "Self-practice splits a quiz into server-side parts of at most 30 questions, stored on the attempt, not a new table"
author: Vuong
date: 2026-12-09
branch: feat/self-practice-from-bank
id: l-8bbd4698
scope: repo
status: active
src: agent
touches:
  - contracts/graphql/schema.graphqls.sha256
  - contracts/openapi/erg-openapi.json
  - contracts/openapi/erg-openapi.sha256
  - src/main/java/com/erg/ergspringboot/common/dto/lms/LmsRuntimeDtos.java
  - src/main/java/com/erg/ergspringboot/common/response/elearning/StudentEngagementResponses.java
  - src/main/java/com/erg/ergspringboot/controller/elearning/graphql/StudentEngagementGraphQlController.java
  - src/main/java/com/erg/ergspringboot/elearning/StudentTierOperations.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/RankEngine.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentRankReader.java
  - src/main/java/com/erg/ergspringboot/lms/LmsAssignmentAccessPolicy.java
---

## Decided
- BUG-035 "Tự ôn": a quiz with n questions is cut into ceil(n/30) parts of near-equal size, in active-version order. The part number lives in the attempt's policy_snapshot "part"; no migration was needed.
- An old practice attempt with no part counts as part 0 (the whole quiz). Its best score is shown only when the quiz has a single part.
- The server grades only the part's runtime ids. The frontend filters the package to those ids, and its local session key is `${quizId}#part${n}`, so each part keeps its own progress on the device.
- Self-practice XP has one 1000 XP daily cap on the Vietnam day (RankEngine.PRACTICE_DAILY_CAP), replacing the per-tier caps.
- The catalog draws on the system bank (portal is not 'teacher') for the subject/Module allocations of the student's class. When the class has none, it falls back to all of the tenant's quizzes. Quizzes used by a testing assignment are left out.

## Watch out
- Republishing a quiz version reshuffles its parts, but best scores stay under the old part numbers.
- Starting a different part closes the open practice attempt, which gets graded.

In the code: lms/SelfPracticeParts.java, AssignmentRecipientScope.SELF_PRACTICE_QUIZ_IDS_SQL, StudentRankReader.selfPracticeCatalog, SelfPracticeCatalogSqlIntegrationTest.
