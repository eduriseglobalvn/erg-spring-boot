---
title: "A class studies one level of a subject per school year, and each level has its own curriculum framework (KCT)"
author: Vuong
date: 2026-12-05
branch: fix/class-log-no-level-guess
id: l-165342e5
scope: repo
status: active
src: agent
---

## Decided
Owner, 05/12/2026: each level (module) of a subject is its own KCT, and a class studies exactly one level of a subject in a school year. So the level of a class comes from its subject allocation or its timetable slot, and the class log never guesses a level: no level, no KCT.

## Tried and ruled out
Counting PPCT periods per level, a start date per level, several levels per class and year, a level id on the class-log query and on each class-log row: all only matter if a class changes level mid-year, which the owner said does not happen. Not built.
Filtering the class-log fallback by the slot's subject: the loop over every subject allocated to the class is on purpose, a timetable subject that is not a curriculum subject shows the KCT of the allocated one.

## Watch out
On 02/12/2026 the KCT of Level 3 was saved into all three levels of IC3 GS6, and the topics of every level were created from it. Level 1 questions and quizzes had been entered by topic position of the Level 1 KCT, so they sat under Level 3 topic names; fixed on production by renaming the topics (ids kept), not by moving questions. If questions look like they are in the wrong topic, compare the topic order with that level's own KCT before moving anything.

In the code: `CurriculumLookup.framework`, `LessonLogIT.aTimetableSubjectWithoutAProgramReadsTheKctOfTheSubjectAllocatedToTheClass`, table `curriculum_class_subject_allocations` (one level per class, subject, year).
