---
title: "CI skips its tests when the exact same code tree already passed, and the slow test job runs in four parallel parts"
author: Vuong
date: 2026-11-29
branch: ci/faster-deploy
id: l-6ccf027a
scope: repo
status: active
replaces: l-154e705b
src: agent
touches:
  - ".github/workflows/ci.yml"
  - docs/runbooks/ci-speed-and-self-hosted-runner.md
---

## Decided
- Pushes to staging/main (and the staging -> main PR) usually carry a tree already green in its PR. CI looks for an artifact named after the tree SHA (written only when every check job passed, in this repo, not a fork) and skips all checks when found, so deploy starts within a minute of the merge. Schedule and manual runs never skip; any API error runs the full CI.
- Match by tree, not commit: the PR run reports the PR head, not the test-merge commit that was tested.
- The slow job runs as 4 shards: round robin over sorted test files, the other shards' files passed as surefire/failsafe excludesFile.

## Tried and ruled out
- includesFile for sharding: surefire unions it with the pom includes, so it cannot narrow.

## Watch out
- An excludesFile drops surefire's default `**/*$*` exclude: @Nested classes then ran standalone in every shard (2905 surefire tests instead of 2383). The file's first line restores it.
- A contract test reads ci.yml as text: keep the job id `verify:` and `docker build --target jvm-runtime .`.

In the code: .github/workflows/ci.yml jobs tested-before, verify (matrix shard), image, record-tree; artifact ci-passed-tree-<tree>; docs/runbooks/ci-speed-and-self-hosted-runner.md; CiPortalGatesContractTest.
