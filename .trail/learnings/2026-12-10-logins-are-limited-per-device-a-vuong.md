---
title: Logins are limited per device; a new device never signs out the others
author: Vuong
date: 2026-12-10
branch: feat/device-sessions
id: l-1e22381e
scope: repo
status: active
src: agent
touches:
  - contracts/openapi/erg-openapi.json
  - contracts/openapi/erg-openapi.sha256
  - docs/architecture/api-inventory.md
  - src/main/java/com/erg/ergspringboot/auth/AuthOperations.java
  - src/main/java/com/erg/ergspringboot/auth/internal/login/AuthLoginUseCase.java
  - src/main/java/com/erg/ergspringboot/auth/internal/login/SessionIssuer.java
  - src/main/java/com/erg/ergspringboot/auth/internal/session/AuthSessionLifecycleUseCase.java
  - src/main/java/com/erg/ergspringboot/common/response/auth/AuthResponses.java
  - src/main/java/com/erg/ergspringboot/common/response/lms/LmsOperationalResponses.java
  - src/main/java/com/erg/ergspringboot/controller/auth/AuthController.java
---

## Decided
Logins are limited per device, not per session. A login from a new browser no longer signs out other devices (the old "session_replaced" rule logged a teacher's phone out whenever they logged in on the school PC). Students: up to 4 devices; a device frees its slot on logout or after 2h without a token refresh; a 5th device is refused (409 DEVICE_LIMIT_EXCEEDED) and a PENDING approval row is written for the class teacher, who can approve it once or remove a device. Staff: up to 5 devices; a 6th signs out only the least recently used device, and a new device sends an in-app notification.
Anti cheating: the same attempt opened on a second device (different session) kicks the older socket with a "taken_over" frame and bumps integrity counter otherDeviceCount, shown to the teacher as "nghi làm hộ".

## Watch out
- The device key is the client deviceId (fallback "web"); idle means lastActiveAt older than the timeout, and lastActiveAt only moves on login and refresh.
- The refused login rolls back the login transaction, so the approval row is written in a separate transaction.
- The attempt holder map is in memory (single instance). The frontend must not resubscribe after "taken_over", or the two devices kick each other back and forth.

In the code: SessionIssuer.admitStudentDevice/admitStaffDevice, AuthLoginUseCase.requestDeviceApproval, AttemptRealtimeChannel.hold, config erg.auth.student-device-limit / staff-device-limit / device-idle-timeout (ERG_AUTH_STUDENT_DEVICE_LIMIT, ERG_AUTH_STAFF_DEVICE_LIMIT, ERG_AUTH_DEVICE_IDLE_TIMEOUT), migration V231.
