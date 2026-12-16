---
title: "Never commit the trail branch cache: gitleaks reads its commit hashes as API keys"
author: Vuong
date: 2026-12-16
branch: fix/timekeeping-prod-bugs
id: l-1fc32e55
scope: repo
status: active
src: agent
---

## Decided
- Leave the trail branch cache out of every commit. Trail rewrites it on each run, so `git add -A` picks it up, and the "Dependency and secret scan" job (gitleaks, generic-api-key rule) fails the PR on its branch-name → commit-hash pairs.

## Tried and ruled out
- A follow-up commit restoring the file from main: gitleaks scans each commit in the PR range, so the first commit still fails. Only rewriting that commit or squash-merging clears it.

## Watch out
- Stage files by name, or `git restore --staged .trail/cache` before committing.

In the code:
- `.trail/cache/.cache/trail-branches.json` (tracked on main)
- CI "Dependency and secret scan" → gitleaks step, `.gitleaksignore`
