---
title: Live progress socket was refused because a browser WebSocket cannot carry the bearer token
author: Vuong
date: 2026-12-02
branch: feat/live-monitor
id: l-daee598e
scope: repo
status: active
src: agent
touches:
  - contracts/openapi/erg-openapi.json
  - contracts/openapi/erg-openapi.sha256
  - docs/architecture/api-inventory.md
  - src/main/java/com/erg/ergspringboot/lms/internal/attempt/AssignmentProgressRealtimeChannel.java
  - src/main/java/com/erg/ergspringboot/lms/internal/quiz/runtime/QuizAttemptGradingService.java
  - src/main/java/com/erg/ergspringboot/platform/realtime/RealtimeSocketConfig.java
  - src/main/java/com/erg/ergspringboot/platform/security/ErgAuthenticationFilter.java
  - src/test/java/com/erg/ergspringboot/controller/lms/LmsRuntimeControllerContractTest.java
  - src/test/java/com/erg/ergspringboot/lms/internal/attempt/AssignmentProgressRealtimeChannelTest.java
  - src/test/java/com/erg/ergspringboot/platform/security/SecurityHardeningTest.java
---

## Decided
Teachers saw "Mất kết nối" on the live progress page in production: the browser WebSocket API cannot set an Authorization header and the BFF cookie path is off in production, so the `/ws` upgrade arrived without credentials and was answered 401; the client gave up after 5 retries. The client now offers the subprotocols `erg` and `bearer.<token>`; `ErgAuthenticationFilter` reads the token from `Sec-WebSocket-Protocol` only for `/ws`, and `RealtimeSocketConfig` answers with `erg`.

## Tried and ruled out
Token in the query string: it lands in access logs and proxy logs.

## Watch out
Never select or echo the `bearer.` entry as the accepted subprotocol (browsers drop the socket and the token would be reflected). Do not widen the header read beyond `/ws`.

In the code: `platform/security/ErgAuthenticationFilter.java`, `platform/realtime/RealtimeSocketConfig.java`, `SecurityHardeningTest`; FE `src/lib/realtime/realtime-client.ts` in erg-system.
