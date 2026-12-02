---
title: "A new tenant table needs its own index starting with tenant_id, even when the primary key already starts with it"
author: Vuong
date: 2026-12-02
branch: feat/trial-feedback
id: l-fd883c03
scope: repo
status: active
src: agent
---

## Decided
The migration for student remarks failed CI although it had row-level security, the policy and a primary key led by tenant_id. The policy test reads the table definition only up to the first closing bracket, so a key declared at the end of the table is not seen once any column has a length like varchar(255). An explicit index led by tenant_id satisfies it, and is what the sibling tables do.

## Watch out
- The test is a text check, not a database check; it passes locally only if you run it, and unit tests of the feature do not cover it.
- Write the policy with (select current_setting(...)) like the sibling tables, not the bare call.

In the code:
- TenantMigrationPolicyContractTest, V209__lms_student_remarks.sql, V203__class_teachers.sql as the model
