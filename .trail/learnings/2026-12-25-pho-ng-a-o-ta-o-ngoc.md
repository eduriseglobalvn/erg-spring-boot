---
title: "Phòng đào tạo's confirmation locks a class log week; an append-only event table holds it"
author: Ngoc
date: 2026-12-25
branch: feat/class-log-approval
id: l-96545fcf
scope: repo
status: active
src: agent
touches:
  - contracts/graphql/schema.graphqls.sha256
  - src/main/java/com/erg/ergspringboot/authorization/catalog/PermissionCatalog.java
  - src/main/java/com/erg/ergspringboot/lms/LessonReportNotifier.java
  - src/main/java/com/erg/ergspringboot/lms/internal/academicrecord/LmsAcademicRecordUseCase.java
  - src/main/java/com/erg/ergspringboot/lms/internal/classlog/LessonLogCommandUseCase.java
  - src/main/java/com/erg/ergspringboot/lms/internal/classlog/LessonLogDtos.java
  - src/main/java/com/erg/ergspringboot/lms/internal/classlog/LessonLogException.java
  - src/main/java/com/erg/ergspringboot/lms/internal/classlog/LessonLogGraphQlController.java
  - src/main/java/com/erg/ergspringboot/lms/internal/classlog/LessonLogQueryUseCase.java
  - src/main/java/com/erg/ergspringboot/lms/internal/classlog/LessonLogReader.java
---

Decided (owner, 25/12/2026): once Phòng đào tạo or an admin confirms a teacher's class log for a school and week, nobody edits it. The teacher asks with a reason, an admin reopens, and every step and edit is kept.
Why lms_lesson_log_week_events is append only: the newest row is the state and the older rows are the history, so reopening never overwrites who confirmed and when. It is separate from confirmed_by, which is the teacher's own confirmation.
A week with a period not taught or not logged cannot be confirmed: the lock would freeze a log the teacher still owes.
Absentees are part of the log but live in lms_attendance_records, which keeps no old value. So upsertAttendance checks the lock too, and saveAttendanceAndLog writes an "absentees" row to lms_lesson_log_changes.
Watch out: a period with two main teachers is locked as soon as either teacher's week is confirmed, but only the confirmed teacher can ask for it to be reopened.
Watch out: schema.graphqls is assembled from graphql/modules. Editing only the assembled file (as the chat lock PR did) makes the next `assemble-graphql-schema.cjs --write` drop the change.
