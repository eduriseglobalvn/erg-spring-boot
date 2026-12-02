---
title: "Refresh-token reuse has a 20 s grace for the just-rotated token"
author: Vuong
date: 2026-12-02
branch: fix/refresh-reuse-grace
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/auth/internal/refresh/AuthRefreshUseCase.java
---

## Decided
Staging bug A2: on 3G or with several tabs a refresh response is lost and the client retries with the token that was just rotated, which used to revoke every session (refresh_token_reuse). Now, if the presented token equals the session's previousRefreshTokenHash and refreshTokenRotatedAt is within erg.auth.refresh-reuse-grace (default 20s), the session is rotated again off its latest token instead of revoked.

The server only stores hashes, so it cannot hand back the already-issued successor; it issues a fresh pair. The grace rotation keeps previousRefreshTokenHash and refreshTokenRotatedAt unchanged (window never extends) and writes no history row, so the orphaned successor just becomes invalid (plain 401, no revoke). Older tokens (in refresh_token_history) and retries after the window still revoke.

## Watch out
lockByPreviousRefreshTokenHash runs before findByPreviousRefreshTokenHash on purpose: a plain read first would leave a cached entity in the persistence context and the locked query would not refresh its state.
