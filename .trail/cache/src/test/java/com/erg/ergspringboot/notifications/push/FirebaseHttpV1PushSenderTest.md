# src/test/java/com/erg/ergspringboot/notifications/push/FirebaseHttpV1PushSenderTest.java

- FirebaseHttpV1PushSenderTest · class · L19-L152 — class FirebaseHttpV1PushSenderTest
- tearDown · method · L23-L28 — @AfterEach void tearDown()
- sendsHttpV1RegistrationTokenPayload · method · L30-L66 — @Test void sendsHttpV1RegistrationTokenPayload() throws Exception
- mapsRetryAfterForQuotaErrors · method · L68-L86 — @Test void mapsRetryAfterForQuotaErrors() throws Exception
- mapsUnregisteredTargetAsInvalidTarget · method · L88-L106 — @Test void mapsUnregisteredTargetAsInvalidTarget() throws Exception
- sender · method · L108-L119 — private FirebaseHttpV1PushSender sender(int port)
- server · method · L121-L132 — private HttpServer server(ExchangeHandler handler) throws IOException
- port · method · L134-L136 — private int port()
- respond · method · L138-L146 — private void respond(HttpExchange exchange, int status, String body, String retryAfter) throws IOException
- ExchangeHandler · interface · L148-L151 — @FunctionalInterface private interface ExchangeHandler
- handle · method · L150-L150 — void handle(HttpExchange exchange) throws Exception;
