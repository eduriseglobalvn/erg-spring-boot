---
title: "CI skips its tests when the exact same code tree already passed, and the slow test job runs in four parallel parts"
author: Vuong
date: 2026-11-29
branch: ci/faster-deploy
id: l-154e705b
scope: repo
status: active
src: agent
touches:
  - ".github/workflows/ci.yml"
  - docs/runbooks/ci-speed-and-self-hosted-runner.md
---

## Decided
- A push to staging/main (and the staging -> main pull request) usually carries a tree that already passed CI in its pull request. CI now looks for proof that this exact tree passed (an artifact named after the tree SHA, written only when every check job was green) and skips all check jobs when found. The run is green in under a minute, so the deploy that follows it starts right after the merge.
- Matching is by tree SHA, not commit SHA: the merge commit is new, but its tree equals the pull request's test-merge tree when the branch was up to date with its target.
- The skip lives in CI, not as a new push trigger in the deploy workflow: deploy keeps its single path (workflow_run on a green push run, plus the hand-typed sha check that needs a green push run).
- The nightly schedule and a manual "Run workflow" never skip.
- The slow job is split into 4 shards by test file (round robin over the sorted file list, the other shards' files passed as surefire/failsafe excludesFile). Each shard has its own runner and Postgres, so no shared DB or port.

## Tried and ruled out
- Matching the pull request run's head SHA: the API reports the PR head, not the test-merge commit that was actually tested, and its tree differs whenever the target branch moved.
- Including files via includesFile: surefire appends those to the pom's include patterns (a union), so it cannot narrow to one shard. Excludes append too, which is why the shard excludes the other three.

## Watch out
- Proof artifacts from fork runs are ignored (head_repository_id must equal repository_id); any API error means the full CI runs, never a skip.
- The image build now runs on every pull request, because the main push usually skips it.
- A test-count or contract test reads ci.yml as text: the job id `verify:` and the string `docker build --target jvm-runtime .` must stay.

In the code: .github/workflows/ci.yml jobs tested-before, verify (matrix shard), image, record-tree; artifact name ci-passed-tree-<tree>; docs/runbooks/ci-speed-and-self-hosted-runner.md (undo table, self-hosted runner and GHCR plan); CiPortalGatesContractTest asserts ci.yml strings.
