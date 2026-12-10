---
title: "Assignment names come from the quiz topic, and re-assigning numbers it Topic (2), (3) without renaming earlier ones"
author: Vuong
date: 2026-12-10
branch: feat/assign-title-from-topic
id: l-e84b8963
scope: repo
status: active
src: agent
touches:
  - contracts/openapi/erg-openapi.json
  - contracts/openapi/erg-openapi.sha256
  - src/main/java/com/erg/ergspringboot/common/request/quiz/AssignmentRequests.java
  - src/main/java/com/erg/ergspringboot/lms/internal/core/AssignmentReassignNaming.java
  - src/main/java/com/erg/ergspringboot/lms/internal/core/LmsAssignmentCommandService.java
  - src/test/java/com/erg/ergspringboot/lms/internal/core/AssignmentReassignNamingIntegrationTest.java
  - src/test/java/com/erg/ergspringboot/lms/internal/core/AssignmentReassignNamingTest.java
---

## Decided
Owner rule 10/12/2026 replaces the "… 1 / … 2" naming bullet in l-1ca664fb (the training/testing rules there still hold).
- When the request has no title, the base name is the topic (lms_quizzes.category_id -> curriculum_topics.name) of the first quiz, falling back to the quiz title. A title sent in the request still wins.
- CreateAssignmentRequest.copies (1..20, default 1) creates N separate assignments in one call. N=1 gives the plain name, N>1 gives "Base (1)".."Base (N)". Each copy gets idempotency key "key" for copy 1 and "key#n" for the rest, since the key is unique per tenant. The response is the first copy.
- Numbering counts visible (assigned/active/published) assignments with the same tenant, class, base name and target (class mode, or the same student set). The next number continues after the highest one. Earlier assignments are never renamed.
- Migration V226 renamed open, visible assignments to their topic name once. Several with the same topic and target became "(1)".."(n)" by created_at. It is idempotent and bumps record_version and updated_at only on rows it changes.

## Watch out
The numbering runs under a pg advisory xact lock per tenant:class:base, so two concurrent creates do not get the same number. The reassign preview only covers class mode.
In the code: AssignmentReassignNaming (number, preview, base), LmsAssignmentCommandService (MAX_COPIES), V226__lms_assignment_title_from_topic.sql.
