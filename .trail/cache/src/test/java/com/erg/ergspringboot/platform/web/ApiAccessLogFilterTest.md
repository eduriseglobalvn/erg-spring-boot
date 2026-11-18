# src/test/java/com/erg/ergspringboot/platform/web/ApiAccessLogFilterTest.java

- ApiAccessLogFilterTest · class · L21-L87 — @ExtendWith(OutputCaptureExtension.class) class ApiAccessLogFilterTest
- clearSecurityContext · method · L24-L27 — @AfterEach void clearSecurityContext()
- masksSensitiveQueryStringValues · method · L29-L46 — @Test void masksSensitiveQueryStringValues(CapturedOutput output) throws ServletException, IOException
- leavesQueryStringIntactWhenSensitiveMaskingDisabled · method · L48-L57 — @Test void leavesQueryStringIntactWhenSensitiveMaskingDisabled(CapturedOutput output) throws ServletException, IOException
- prefersPrincipalIdentityOverSpoofableHeaders · method · L59-L86 — @Test void prefersPrincipalIdentityOverSpoofableHeaders(CapturedOutput output) throws ServletException, IOException
