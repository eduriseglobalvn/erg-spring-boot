---
title: Realtime sockets close when their login session ends
author: Vuong
date: 2026-11-29
branch: feat/realtime-gateway
id: l-5d45022c
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/auth/internal/session/AuthSessionLifecycleUseCase.java
  - src/main/java/com/erg/ergspringboot/platform/realtime/RealtimeHub.java
  - src/main/java/com/erg/ergspringboot/users/persistence/auth/AuthSessionRepository.java
  - src/test/java/com/erg/ergspringboot/auth/AuthOperationsFlowTest.java
  - src/test/java/com/erg/ergspringboot/platform/realtime/RealtimeHubTest.java
---

## Decided
- A socket is authorised only at the handshake, so ended sessions are swept: every 20 s each instance asks the DB which of its sockets' session ids are still live (not revoked, not expired, user ACTIVE, same rule as SessionService) and closes the rest with POLICY_VIOLATION "Session ended".
- The sweep is the catch-all because sessions are revoked from many places (logout, logout-all, refresh reuse, password or credential reset, account lock, admin). Logout and logout-all also close their sockets right after commit, so the user does not wait for the sweep.
- No cluster lock: each instance only knows its own sockets.

## Watch out
- user_sessions is RLS-protected; the scheduled sweep runs in TenantContext.maintenance().
- A new revocation path needs nothing extra; it is closed within 20 s. Call RealtimeHub.closeSessionsAfterCommit when it must be immediate.

In the code: auth/internal/session/RealtimeSessionGuard, AuthSessionRepository.findLiveSessionIds, RealtimeHub.openSessionIds/closeSessions/closeSessionsAfterCommit, AuthSessionLifecycleUseCase.logout/logoutAll.
