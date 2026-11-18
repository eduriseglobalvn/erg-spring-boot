# src/test/java/com/erg/ergspringboot/platform/webhook/WebhookSecurityTest.java

- WebhookSecurityTest · class · L18-L86 — class WebhookSecurityTest
- discordVerifierAcceptsRawBodySignedWithFreshTimestamp · method · L21-L38 — @Test void discordVerifierAcceptsRawBodySignedWithFreshTimestamp() throws Exception
- discordVerifierRejectsStaleTimestampBeforeSignatureWork · method · L40-L51 — @Test void discordVerifierRejectsStaleTimestampBeforeSignatureWork()
- telegramTokenComparisonFailsClosed · method · L53-L61 — @Test void telegramTokenComparisonFailsClosed()
- replayGuardRejectsAnExistingReceipt · method · L63-L79 — @Test void replayGuardRejectsAnExistingReceipt()
- properties · method · L81-L85 — private WebhookProperties properties()
