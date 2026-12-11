---
title: "One create with several ticked packages makes one assignment per package, named Chủ đề N after its topic"
author: Vuong
date: 2026-12-11
branch: fix/assign-every-package
id: l-66c1a772
scope: repo
status: active
src: agent
---

## Decided
- A student only ever opens an assignment's own quizId, so a create with several quizIds makes one assignment per distinct quiz (times copies). It used to keep only the first quiz, so ticking 2 packages gave students 1 (BUG-059, 11/12/2026).
- The name taken from the topic is "Chủ đề N: <topic>". N is the topic's place in its level, counted the same way as the teacher score sheet: sortOrder, then code, archived topics left out (BUG-060). A name that already starts "Chủ đề <digit>" is kept as it is. A title sent by the API caller is kept too.

## Watch out
- Each package's batch is numbered after the previous package's batch is saved. Two packages with the same topic therefore get "(2)" after the first. This relies on JPA AUTO flush before the `earlier` query.
- Assignments created before the fix are not renamed or split.

In the code: LmsAssignmentCommandService.create (per-quiz loop, idempotency key `key`, `key#2`...), AssignmentReassignNaming.base / topicTitle.
