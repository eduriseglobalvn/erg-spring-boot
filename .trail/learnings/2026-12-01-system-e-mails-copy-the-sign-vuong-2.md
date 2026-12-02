---
title: "System e-mails copy the sign-in screen's look, and the code mail copies through a web page"
author: Vuong
date: 2026-12-01
branch: feat/mail-copy-code-button
id: l-4cf1b609
scope: repo
status: active
replaces: l-9ba6ba5c
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/auth/AccountMailTemplates.java
  - src/test/java/com/erg/ergspringboot/auth/AccountMailTemplatesTest.java
---

## Decided
Owner (01/12/2026): every system e-mail looks like the ERG sign-in screen (bubble backdrop, white floating card, logo lockup on the left, values drawn like text fields, one full-width blue button). The new-account mail also gets a big greeting and "three steps to start". The admin reset has its own mail; it used to reuse the invite and say the account had just been created.

The code mail's "Sao chép mã" button opens the frontend page /copy-code with the code after "#": mail clients run no script, and a fragment never reaches a server or its logs.

## Tried and ruled out
- A plain white card with a text mark, then a pale-blue header band: both rejected as not matching the app. Copy the sign-in page, do not invent a style.
- Putting the code in a query string: it would land in access logs.

## Watch out
- Outlook desktop shows no backdrop picture and no rounded corners.
- The backdrop on the media host is 3000x2000; a smaller copy for mail is still to do.
- Lifetime and attempt limit in the mail are read from the verification service.
- Production lines over 160 characters fail a ratchet test; wrap long HTML.

In the code: `AccountMailTemplates`, `SmtpAccountMailSender`, `AccountVerificationService.EXPIRY` / `MAX_ATTEMPTS`, `erg.mail.app-url`, `erg.mail.asset-url`, `ClassSizeRatchetTest`; frontend `copy-code-page.tsx`.
