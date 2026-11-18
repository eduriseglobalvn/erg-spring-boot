# src/test/java/com/erg/ergspringboot/platform/security/GraphQlSecurityGuardContractTest.java

- GraphQlSecurityGuardContractTest · class · L18-L125 — class GraphQlSecurityGuardContractTest
- setUp · method · L23-L27 — @BeforeEach void setUp()
- securityConfigRequiresAuthenticatedPostToGraphQlEndpoint · method · L29-L39 — @Test void securityConfigRequiresAuthenticatedPostToGraphQlEndpoint() throws IOException
- graphQlRequestsMustDeclareOperationName · method · L41-L52 — @Test void graphQlRequestsMustDeclareOperationName() throws Exception
- graphQlIntrospectionIsRejectedWhenDisabled · method · L54-L65 — @Test void graphQlIntrospectionIsRejectedWhenDisabled() throws Exception
- graphQlBodyOverTheConfiguredLimitIsRejectedBeforeParsing · method · L67-L77 — @Test void graphQlBodyOverTheConfiguredLimitIsRejectedBeforeParsing() throws Exception
- oversizedVariableArraysAreRejectedBeforeResolverExecution · method · L79-L91 — @Test void oversizedVariableArraysAreRejectedBeforeResolverExecution() throws Exception
- rotatingOperationNameDoesNotEscapeThePerUserRateLimit · method · L93-L117 — @Test void rotatingOperationNameDoesNotEscapeThePerUserRateLimit() throws Exception
- graphQlRequest · method · L119-L124 — private MockHttpServletRequest graphQlRequest(String body)
