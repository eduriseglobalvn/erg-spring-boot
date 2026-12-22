---
title: "Một test so khớp đề mẫu luôn đỏ khi chạy cả bộ test trên máy dev, trên CI thì bỏ qua"
author: Vuong
date: 2026-12-22
branch: feat/chat-presence
id: l-171af5c1
scope: repo
status: active
src: agent
touches:
  - src/test/java/com/erg/ergspringboot/service/lms/QuestionBankDemoSeedParityTest.java
  - contracts/graphql/schema.graphqls.sha256
  - scripts/graphql-schema-contract-lib.cjs
  - scripts/export-openapi-contract.cjs
---

## Decided
Khi chạy `./mvnw verify` trên máy dev có thư mục frontend `../erg-system` nằm cạnh, `QuestionBankDemoSeedParityTest` có thể fail vì nó so seed đề mẫu backend với bản demo dạng câu hỏi bên frontend. Đó là lệch giữa hai repo, không phải lỗi của nhánh đang làm. Trên CI không có thư mục bên cạnh nên test tự bỏ qua (`assumeTrue`).

## Watch out
Đừng sửa code của tính năng đang làm chỉ để test này xanh. Chỉ xử lý khi nhánh của bạn có đụng tới seed đề mẫu hoặc các dạng câu hỏi demo.

In the code: `src/test/java/com/erg/ergspringboot/service/lms/QuestionBankDemoSeedParityTest.java` (FE_QUIZ_ROOT trỏ `../erg-system`).
A PR that shows "no checks reported" for a long time is almost always conflicting with main: GitHub does not create the pull_request merge ref, so erg-spring-ci never starts. Merge main first.

Migration numbers collide often because several branches take the next V number at once; after merging main, list db/migration/postgres and renumber yours if main took the same version (Flyway refuses duplicates). Also rewrite contracts/graphql/schema.graphqls.sha256 instead of hand-merging it.

In the code: gh pr view N --json mergeable,mergeStateStatus; checksum via scripts/graphql-schema-contract-lib.cjs checksumFile(canonicalSchema(...)); openapi via node scripts/export-openapi-contract.cjs --file target/runtime-openapi.json
