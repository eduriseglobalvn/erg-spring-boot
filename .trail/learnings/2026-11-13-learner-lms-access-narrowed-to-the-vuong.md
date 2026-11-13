---
title: "Learner LMS access narrowed to the student portal paths, held by a matrix test"
author: Vuong
date: 2026-11-13
branch: test/student-api-allowlist
id: l-60c57e87
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/platform/security/AuthorizationCapabilityPolicy.java
  - src/main/java/com/erg/ergspringboot/platform/security/ErgAuthenticationFilter.java
  - src/main/java/com/erg/ergspringboot/controller/profiles/ProfileController.java
---

## Decided

STU-03 (fable G1-09): a STUDENT-only principal enters `/api/v1/lms` only on the paths the erg-system student portal calls, `AuthorizationCapabilityPolicy.LEARNER_LMS_PATHS` (attempt start/draft/answer/sync/submit/import, `quizzes/*/package`, `students/me/**`). The check runs in `ErgAuthenticationFilter.canAccessRequestedPortal`, the only caller that sees the path; `ErgPolicyService` and `PermissionAuthorizationManager` keep the path-less coarse check because the filter has already rejected everything else with `PORTAL_SESSION_MISMATCH`.

This goes against the 11/11 learning that ruled out listing learner paths ("one missed path locks every student out"). What changed: `StudentApiAllowlistMatrixTest` calls every REST mapping and every GraphQL operation field with the live grants of `role_lms_student` and fails both ways - a learner reaching an API outside its allowlist, and a learner blocked from an allowlisted student-portal call. A missed path now fails CI instead of production, as long as the new call is added to `STUDENT_PORTAL_REST`.

## Watch out

- A new student-portal call under `/api/v1/lms` needs two edits: the pattern in `LEARNER_LMS_PATHS` and the `METHOD /pattern` in `StudentApiAllowlistMatrixTest.STUDENT_PORTAL_REST`. Skip the first and students get 403 `PORTAL_SESSION_MISMATCH`.
- GraphQL selections must not use `__typename`: `GraphQlGuardFilter` treats it as introspection and answers HTTP 403 `FORBIDDEN`, which looks like a denial but is not one.
- The matrix found `POST /api/v1/profiles` open to any signed-in account for any `user_id`; it now requires the own user or `users.manage`.
