---
title: "Teachers get a school and its classes by being put in charge of them, with no timetable"
author: Vuong
date: 2026-12-01
branch: feat/class-teachers
id: l-2ab97277
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/lms/persistence/ClassroomRepository.java
---

## Decided
Owner decision, 01/12/2026: a school manager assigns the classes a teacher is in charge of ("Gán lớp phụ trách"). The link lives in its own table `class_teachers` (V203, tenant RLS) and is a fourth teaching-scope source next to homeroom teacher, homework the teacher assigned and a published timetable period. It is counted inside `ClassroomRepository.findTeacherManagedSchoolIds` and `findTeacherClassOptions`, so every reader (session bootstrap schools/classes, principal CLASS scope through `LmsTeacherClassScopeProvider`, class log, attendance, leaderboard, discussion moderation, homework class options) agrees without its own change. A class can have several such teachers and they need not be the homeroom teacher.

## Ruled out
CLASS-scoped `user_role_assignments` as the storage: it already feeds the principal's CLASS scope, but not the school list or `findTeacherClassOptions`; using it would pull the auth entity and a role id into the LMS queries, and granting it needs `rbac.role.assign`, which a school manager does not hold.

## Watch out
The teacher's class scope is cached with the principal (`PrincipalCache`, 120 s). `ClassTeacherService.replace` calls `principals.evictUser(teacherUserId)`; any new writer of `class_teachers` must do the same or the teacher waits for the TTL. Only accounts in `UserDirectoryPort.findCalendarTeachersByTenant` (active, role_lms_teacher or role_lms_subject_teacher) can be added, the same list the timetable picker uses; removing stays allowed after the account loses the role. API guard: `lms.class.manage` plus the school scope, on both `schoolClassTeachers` and `setSchoolTeacherClasses`.
