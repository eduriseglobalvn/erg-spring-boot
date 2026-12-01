---
title: "All live traffic shares one /ws socket with topics, and a teacher's time change extends running attempts but never cuts them"
author: Vuong
date: 2026-11-29
branch: feat/realtime-gateway
id: l-5b57a84b
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/common/dto/lms/LmsRuntimeDtos.java
  - src/main/java/com/erg/ergspringboot/lms/internal/attempt/AttemptDeadlinePolicy.java
  - src/main/java/com/erg/ergspringboot/lms/internal/attempt/AttemptResponses.java
  - src/main/java/com/erg/ergspringboot/lms/internal/attempt/LmsAttemptUseCase.java
  - src/main/java/com/erg/ergspringboot/lms/internal/core/LmsAssignmentCommandService.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameModel.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/GameRoomManager.java
  - src/main/java/com/erg/ergspringboot/lms/internal/game/LmsGameController.java
  - src/main/java/com/erg/ergspringboot/lms/persistence/AttemptRepository.java
---

## Decided
- One WebSocket endpoint `/ws` for every realtime feature. Frames: client `{op:sub|unsub|msg|ping, topic, type, data}`, server `{topic,type,data,seq?}`, `{op:pong}`, `{op:closed,topic}`. A feature is a `RealtimeChannel` bean owning a topic prefix (`game:<roomId>`, `attempt:<attemptId>`); it checks access in `subscribe` and throws `RealtimeRejection` to refuse.
- Teacher changes due date / duration of an assignment: a running attempt gets max(live deadline, deadline it started with). More time applies at once, less time only to later attempts. Started with no limit = never cut. Teacher removes the limit with maxDurationMinutes = 0 (update ignores null fields). The new deadline is pushed on `attempt:<id>` after commit.
- Exercises in the bank carry no duration; it is set when assigning (empty = no limit).
## Tried and ruled out
- One socket path per feature (`/ws/games/{roomId}`): each new feature needed its own config, auth, keep-alive and reconnect code. STOMP/SockJS: heavier, and the games protocol already had its own seq/resume.
## Watch out
- Hub is in memory, single node. Running two backend instances needs a broker (Redis pub/sub) behind `RealtimeHub.publish`.
- Socket threads have no SecurityContext: the handshake stores `Caller(principal, authentication)` in session attributes; channels check permissions with `MethodAuthorizationEvaluator.isAllowedAny(caller.authentication(), ...)`.
- Clients ping every 25 s because the Cloudflare tunnel drops idle connections after 100 s.
- The expiry sweep still reads live columns; correct because the effective deadline is never earlier than the live one.
In the code: platform/realtime/RealtimeHub.java, lms/internal/attempt/AttemptDeadlinePolicy.java, AttemptRealtimeChannel.java, lms/internal/game/GameRealtimeChannel.java
