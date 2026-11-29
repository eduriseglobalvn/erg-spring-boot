---
title: Realtime hub pings sockets itself and reaps the ones that stop answering
author: Vuong
date: 2026-11-29
branch: feat/realtime-gateway
id: l-84614629
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/platform/realtime/RealtimeHub.java
  - src/test/java/com/erg/ergspringboot/platform/realtime/RealtimeHubTest.java
---

## Decided
- The hub sends a WebSocket protocol ping to every socket every 25 s and closes (Spring SESSION_NOT_RELIABLE, 4500) any socket that sent nothing, not even a pong, for 80 s. Browsers answer protocol pings without JS, so throttled background tabs stay connected through nginx (proxy_read_timeout 60 s) and Cloudflare (100 s idle).
- Liveness is tracked in the hub (last frame or pong time), not with Tomcat's maxIdleTimeout: Tomcat counts our own outgoing pings as activity, so a dead client would never expire.
- Each session's text buffer is raised to 64 KB; Tomcat's 8 KB default closes the socket with 1009 before the hub's 16K-char check can answer with an error frame.
- At most 10 sockets per user; the 11th is closed with POLICY_VIOLATION.

## Tried and ruled out
- WebTransport/HTTP3 (no Safari 15 / iPhone 7), WebFlux/Netty (rewrites the MVC app), STOMP or Socket.IO (no load gain). Plain RFC 6455 on Tomcat holds 3000 sockets on one topic at p50 26 ms / p99 195 ms in the load test. Scaling past one node means Redis pub/sub behind publish(), not a new protocol.

## Watch out
- Connects beyond server.tomcat.accept-count (100) in one burst are refused at the TCP backlog; the browser client jitters reconnects for that reason.
- A socket stays authorised after logout until it closes.

In the code: platform/realtime/RealtimeHub.java (sweep, pingAll, afterConnectionEstablished); load test RealtimeHubLoadTest (run with -Drealtime.load=true -Drealtime.clients=N).
