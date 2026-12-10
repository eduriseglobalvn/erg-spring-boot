---
title: "Admins hide a curriculum topic from Tự ôn with a column on the topic, enforced in the one self-practice SQL"
author: Vuong
date: 2026-12-10
branch: feat/self-study-topic-toggle
id: l-b685ebaf
scope: repo
status: active
src: agent
touches:
  - contracts/graphql/schema.graphqls.sha256
  - src/main/java/com/erg/ergspringboot/common/response/elearning/StudentEngagementResponses.java
  - src/main/java/com/erg/ergspringboot/controller/elearning/graphql/StudentEngagementGraphQlController.java
  - src/main/java/com/erg/ergspringboot/elearning/StudentTierOperations.java
  - src/main/java/com/erg/ergspringboot/lms/LmsAssignmentAccessPolicy.java
  - src/main/java/com/erg/ergspringboot/lms/internal/core/LmsAssignmentService.java
  - src/main/java/com/erg/ergspringboot/lms/persistence/AssignmentRecipientScope.java
  - src/main/java/com/erg/ergspringboot/lms/persistence/AssignmentRepository.java
  - src/main/resources/graphql/modules/20-elearning.graphqls
  - src/main/resources/graphql/modules/40-mutation-social.graphqls
---

## Decided
- The per-tenant switch is `curriculum_topics.self_practice_hidden` (default false = shown), not a separate settings table: one row per topic already exists per tenant, and a default of "shown" means nothing disappears on deploy.
- The student side is enforced only in `AssignmentRecipientScope.SELF_PRACTICE_QUIZ_IDS_SQL`. The catalog, the part question ids and the attempt-start check (LmsAttemptUseCase) all go through `LmsAssignmentAccessPolicy.selfPracticeQuizIds`, so one predicate covers UI and API; StudentRankReader is untouched.
- The admin screen counts come from `SELF_PRACTICE_BANK_SQL` (same bank rules, no class and no topic switch), so a hidden topic still shows how many questions and parts it would give.
- The JPA entity for curriculum topics does not map the column, so a topic edit through Hibernate never resets it; it is written only by SelfPracticeTopicSettings.setVisible.
- API is GraphQL (`selfPracticeTopics` query, `setSelfPracticeTopicsVisible` mutation), guarded by curriculum.manage.

## Watch out
- Flyway versions must be gap-free and outOfOrder is off. This change took V230 because V226-V229 were reserved for other open PRs, so it can only merge after those land (or must be renumbered).

In the code: AssignmentRecipientScope.java, SelfPracticeTopicSettings.java, V230__curriculum_topic_self_practice_hidden.sql
