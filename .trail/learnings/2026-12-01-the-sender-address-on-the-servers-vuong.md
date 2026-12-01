---
title: "The sender address on the servers already includes a display name, so mail code must parse it, not wrap it"
author: Vuong
date: 2026-12-01
branch: fix/mail-from-with-display-name
id: l-cd96355e
scope: repo
status: active
src: agent
touches:
  - src/main/java/com/erg/ergspringboot/auth/SmtpAccountMailSender.java
  - src/test/java/com/erg/ergspringboot/auth/AccountMailTemplatesTest.java
---

## Decided
- The configured sender is parsed as a full address and its own display name is kept, because wrapping "Name <address>" in a second name gives an invalid sender and the relay refuses the mail with MailSendException. The default name is added only when the setting is a bare address.

## Tried and ruled out
- Blaming staging's mail host or network, because staging and production had identical mail settings and the relay answered from inside the container. The relay refused the sender itself.

## Watch out
- On both servers the sender setting has the form "Name <address>". Tests that use a bare address pass while every real send fails, because the bug only appears with a named sender; this broke all account e-mails on production on 01/12/2026 from 12:38 until the fix.
- The outbox worker logs only the exception class, not the relay's reply, so the cause is not visible in the log.

In the code:
- src/main/java/com/erg/ergspringboot/auth/SmtpAccountMailSender.java (`send`, `InternetAddress`)
- Setting `ERG_MAIL_FROM` / `erg.mail.from`
- src/test/java/com/erg/ergspringboot/auth/AccountMailTemplatesTest.java
