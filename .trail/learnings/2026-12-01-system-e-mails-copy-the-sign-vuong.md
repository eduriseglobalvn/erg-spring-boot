---
title: "System e-mails copy the sign-in screen's look; the owner rejected two invented styles"
author: Vuong
date: 2026-12-01
branch: feat/mail-html-templates
id: l-9ba6ba5c
scope: repo
status: active
src: agent
---

## Decided
Owner (01/12/2026): every e-mail the system sends must look like the ERG sign-in screen: the pastel bubble backdrop, a white floating card, the logo lockup aligned left, values shown like the app's text fields, one full-width blue button. The new-account mail is the exception that gets a big greeting on the backdrop and "three steps to start". Approved drawing: https://claude.ai/artifact/BgFSYE2RCBuWnoy6Hz4o7a

The admin reset gets its own mail. It used to reuse the invite and told people their account had just been created.

## Tried and ruled out
- A plain white card with a text "ERG" mark: owner called it ugly.
- A pale-blue header band with a centred logo: still "not matching our UI". Do not invent a mail style; open the sign-in page and copy it.
- A "copy code" button in the mail itself: mail clients run no script. It needs a small public web page that reads the code from the URL fragment; until that page exists the mail has no copy button.
- Loading Be Vietnam Pro in mails: Gmail and Outlook ignore web fonts, so the stack falls back to the system font.

## Watch out
- Outlook desktop shows neither the backdrop picture nor rounded corners; the frame must still read on the flat fallback tint.
- The backdrop picture on the media host is 3000x2000; a smaller copy for mail is still to do.
- The code lifetime and attempt limit printed in the mail are read from the verification service, never typed by hand.
- A production-line length ratchet (160 chars) fails on long HTML lines; wrap them.

In the code: `AccountMailTemplates`, `SmtpAccountMailSender`, `AccountVerificationService.EXPIRY` / `MAX_ATTEMPTS`, outbox types `ACCOUNT_CREDENTIAL_RESET`, `ACCOUNT_PASSWORD_CHANGED`, config `erg.mail.from-name`, `erg.mail.app-url`, `erg.mail.asset-url` (pictures `bg.jpg`, `pwa.png`), `ClassSizeRatchetTest`.
