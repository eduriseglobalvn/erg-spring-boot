---
title: "An egg warms one degree a piece of work, not one a correct answer"
author: Vuong
date: 2026-12-25
branch: feat/egg-warmth-slower
id: l-2c6972ea
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/common/response/elearning/StudentEngagementResponses.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/PetEngine.java
  - src/main/java/com/erg/ergspringboot/elearning/internal/engagement/StudentPetService.java
  - src/main/resources/graphql/modules/20-elearning.graphqls
  - src/main/resources/graphql/schema.graphqls
  - src/test/java/com/erg/ergspringboot/elearning/internal/engagement/PetEngineTest.java
  - src/test/java/com/erg/ergspringboot/elearning/internal/engagement/StudentPetPracticeTest.java
  - src/test/java/com/erg/ergspringboot/elearning/internal/engagement/StudentRankIntegrationTest.java
---

## Decided
- Owner, 26/12/2026 ("mỗi bài 1 độ"): a first hand-in, or a self-study part's first run of the week, warms the egg 1 degree. Counting every correct answer let a student hatch an egg in one day, faster than new PETs can be made. This replaces the "30/45/60/100 correct answers" rule of 16/12; the numbers stay, as degrees.
- Owner, same day: a day that keeps the hand-in streak gives 1 degree more.
- Eggs already warming keep the number they had, now read as degrees; nothing was taken back, and there is no migration.
- Chosen while building it, not asked by the owner: self-study gives at most 3 degrees a day, and work with no correct answer gives none, else short quizzes or blank hand-ins would hatch an egg in a day again.

## Tried and ruled out
- Doubling the needs to 60/90/120/200 with one degree a correct answer: the owner rejected it, still about one egg in a day or two.

## Watch out
- An egg-speed event multiplies the 1 degree and rounds, so x1.5 gives 2 and x1.4 gives nothing extra.
- The spare degrees are counted from the result rows, because the streak row is made inside the run and is not in the incoming events.

In the code: PetEngine (Event.warmth, PRACTICE_WARMTH_PER_DAY, the STREAK row in run), StudentPetService.practiceEvents and append.
