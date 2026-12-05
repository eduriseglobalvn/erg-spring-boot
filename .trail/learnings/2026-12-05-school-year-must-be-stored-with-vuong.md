---
title: "School year must be stored with a hyphen; fix the spelling in the API, not by hand in the database"
author: Vuong
date: 2026-12-05
branch: fix/academic-year-dash
id: l-2f67adbb
scope: repo
status: active
src: agent
---

## Decided
The school setup screen sends the school year's display name ("2026–2027", en dash) as academicYear. The class log and the curriculum programs (KCT) compute "2026-2027" with a hyphen, so class allocations saved from that screen were never found. The curriculum endpoints now turn every spelling into the hyphen form before storing or looking up, and a migration rewrites the rows already saved.

## Tried and ruled out
Rewriting the 19 production rows by hand: the frontend still asks with the en dash, so the allocation screen would have shown an empty list right after the fix. The API and the data have to change together.

## Watch out
Each level of a subject is its own KCT (owner, 05/12/2026). On 02/12 the same KCT was saved into all three levels of IC3 GS6 because the old dialog defaulted to the first level. When the class log shows the wrong lesson names, check which level the timetable slot carries before suspecting the KCT rows.
A `docker exec -i` inside a script piped to `ssh ... bash -s` swallows the rest of the script as its stdin; give it its own heredoc or `< /dev/null`.

In the code: `CurriculumController.canonicalYear`, `V216__curriculum_academic_year_hyphen.sql`, `CurriculumLookup.academicYear`.
