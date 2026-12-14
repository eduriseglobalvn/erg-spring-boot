---
title: "When gitleaks flags the trail branch cache, only add fingerprints; do not restore the file in a new commit"
author: Vuong
date: 2026-12-14
branch: fix/bug-099-100-rank-be
id: l-68d40095
scope: repo
status: active
src: agent
---

## Decided
Gitleaks bắt nhầm các mã SHA commit trong file cache nhánh của trail là generic-api-key. Cách sửa: thêm dấu vân tay `<sha commit đầy đủ>:<đường dẫn>:generic-api-key:1` vào .gitleaksignore cho từng commit bị bắt, kể cả merge commit.

## Tried and ruled out
Khôi phục file cache về bản của main trong một commit mới. Diff của commit đó lại chứa các giá trị giống SHA nên gitleaks bắt tiếp, mà SHA của commit chưa biết trước khi commit, nên không thể ignore trước được. Bị loại.

## Watch out
Trail tự ghi lại file này ở máy local nên nó hay lọt vào các commit tính năng. Thư mục .trail/cache nằm trong .gitignore nhưng vẫn được track, nên `git add` báo bị ignore.

In the code: .gitleaksignore, .trail/cache/.cache/trail-branches.json, job "Dependency and secret scan" của CI.
