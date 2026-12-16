---
title: "A teacher with no school on the account is timed at the school of their timetable, and the monthly standard counts the whole month"
author: Vuong
date: 2026-12-16
branch: fix/timekeeping-prod-bugs
id: l-9780705a
scope: repo
status: active
src: agent
touches:
  - contracts/graphql/schema.graphqls.sha256
  - src/main/java/com/erg/ergspringboot/lms/internal/classlog/LessonLogDtos.java
  - src/main/java/com/erg/ergspringboot/lms/internal/classlog/LessonLogQueryUseCase.java
  - src/main/java/com/erg/ergspringboot/lms/internal/classlog/LessonLogReader.java
  - src/main/java/com/erg/ergspringboot/timekeeping/internal/admin/TimesheetService.java
  - src/main/java/com/erg/ergspringboot/timekeeping/internal/me/SelfViewService.java
  - src/main/java/com/erg/ergspringboot/timekeeping/internal/schedule/WorkContextResolver.java
  - src/main/java/com/erg/ergspringboot/timekeeping/internal/teaching/TeachingHoursService.java
  - src/main/resources/graphql/modules/55-class-log.graphqls
  - src/main/resources/graphql/schema.graphqls
---

## Decided
- Timekeeping found a teacher's school only from the account scope (user school or a school-scoped role). Teacher accounts on prod carry only the tenant-wide `erg` role, so no teacher had a shift, a check-in place or a row on the timesheet (BUG-122, Dec 2026). The resolver now falls back to the school where the teacher has the most timetable periods within ±31 days, among schools whose timekeeping setup is configured.
- The monthly standard (công chuẩn) counts every working day of the month once a shift exists in that month, even when the shift was created mid-month (BUG-123: Vân Đồn 12/2026 showed 13 days instead of 23). Day-by-day checks (`shiftOn`) still start from the shift's creation.
- Teaching hours (công tiết dạy) list and export stop at the current day in Asia/Ho_Chi_Minh, because a period later in the month has not been taught yet (BUG-125).
## Tried and ruled out
- Asking admins to attach a school to every teacher account by hand: the create-employee form has no school field and there is no screen to add one later.
- Rejecting lesson-log writes for future periods or days off (BUG-124): the log has no time gate by design, a KEEP day off is still taught and a CANCEL day off already removes its periods. Left for the owner to decide.
## Watch out
- A teacher at several schools is timed at the one with the most periods; ties go to the smallest school id.
- In the first month, the ratio of actual to standard days drops because days before the shift existed count as owed.
In the code: `WorkContextResolver.schoolOf/schoolsOf/teachingSchools/standardShiftOn`, `TimesheetService.standardDays`, `SelfViewService.standardUnits`, `TeachingHoursService.periods/export`, `LessonLogReader.daysOff` (tk_holidays → `LessonLogDay.holiday/holidayAction`).
