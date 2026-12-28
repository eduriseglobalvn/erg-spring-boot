---
title: A suspended student stays in the admin list and leaves every teacher list
author: Ngoc
date: 2026-12-28
branch: feat/student-suspend
id: l-72ac6657
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/lms/persistence/StudentRepository.java
---

Decided by the owner, 28/12/2026: a student is never deleted. "Tạm ngưng" is `Student.status = INACTIVE`: the admin list keeps the name, dimmed and after every page of the others; teachers no longer see the student.

Why the filter excludes only INACTIVE instead of keeping only ACTIVE/ENROLLED: PENDING_APPROVAL students must stay visible to the teacher who added them, and rows with a null status exist.

`StudentLoginSuspension` closes the login and its sessions, and opens it again on return; it skips a login still used by an open record at another school, and one that was BLOCKED. A teacher's unlock is refused while the student is INACTIVE. Coming back also grants the class assignments given meanwhile, because `AssignmentRecipientResolver` skips suspended students.

Watch out: any new teacher query over `lms_students` needs the INACTIVE condition next to `preview = false`. Group member counts still include suspended students on purpose: filtering the ids would drop them from the group the next time the teacher saves it.
