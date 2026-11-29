---
title: Connection limits for WebSockets live in nginx as much as in Tomcat
author: Vuong
date: 2026-11-29
branch: feat/realtime-gateway
id: l-e02e361c
scope: repo
status: active
src: agent
touches:
  - ops/docker/compose.native.yml
  - src/main/resources/application.yml
---

## Decided
- The stock nginx:1.27-alpine config (1024 connections per worker, 1024 open files) capped the site at about 2000 WebSockets shared with all HTTP, since every proxied socket holds two nginx connections. We ship our own nginx.conf (16384 per worker, worker_rlimit_nofile 65535) and set the container nofile ulimit.
- Tomcat: max-connections 20000 (default 8192), accept-count 1024 (default 100; a burst beyond it is refused at the TCP backlog). Host somaxconn is 65535.
- Virtual threads default on in application.yml; production already ran with SPRING_THREADS_VIRTUAL_ENABLED=true. With them on, threads.max no longer limits requests; the Hikari pool does.

## Watch out
- Production .env.production pins NGINX_CONTAINER_MEMORY=128m, which overrides the new 512m default. Each open WebSocket costs nginx roughly 16 KB of buffers, so 128m holds only several thousand; raise it on the server when traffic grows.

In the code: ops/docker/nginx/nginx.conf, ops/docker/compose.native.yml (nginx ulimits, mem_limit), application.yml server.tomcat.max-connections / accept-count, spring.threads.virtual.enabled.
