---
title: Self-practice topics stay visible even while a class is being tested on them
author: Vuong
date: 2026-12-25
branch: fix/self-practice-always-visible
id: l-1fe83fde
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/RankModuleBudget.java
  - src/main/java/com/erg/ergspringboot/lms/persistence/AssignmentRecipientScope.java
  - src/test/java/com/erg/ergspringboot/lms/persistence/SelfPracticeCatalogSqlIntegrationTest.java
---

## Decided
On 25/12/2026 the owner chose that a topic always shows in Tự ôn, also when a running or endless test uses the same quiz. This replaces the rule from #278 (hide until the test window ends). The accepted cost: students being tested can practise the same questions.

## Tried and ruled out
- Hiding for good once a quiz was ever used in a test: it emptied topics for every school.
- Hiding only until the test ends: one class's test still emptied the topic for every class for up to a week.
- Hiding only from the class being tested: offered, and the owner declined it.

## Watch out
Do not add the exclusion back as an anti-cheating fix without asking the owner.

In the code: AssignmentRecipientScope.SELF_PRACTICE_BANK_SQL, SelfPracticeCatalogSqlIntegrationTest, issue #294.
