# src/test/java/com/erg/ergspringboot/controller/auth/AuthControllerContractTest.java

- AuthControllerContractTest · class · L23-L91 — class AuthControllerContractTest
- loginReturnsInternalAccountSession · method · L25-L35 — @Test void loginReturnsInternalAccountSession() throws Exception
- refreshReturnsRotatedInternalSessionTokens · method · L37-L45 — @Test void refreshReturnsRotatedInternalSessionTokens() throws Exception
- selfServiceAndSocialAuthRoutesAreNotMounted · method · L47-L57 — @Test void selfServiceAndSocialAuthRoutesAreNotMounted() throws Exception
- mockMvc · method · L59-L66 — private MockMvc mockMvc()
- FakeAuthOperations · class · L68-L90 — private static final class FakeAuthOperations extends AuthOperations
- FakeAuthOperations · method · L69-L71 — private FakeAuthOperations()
- login · method · L73-L84 — @Override public AuthResponse login(LoginRequest request, AuthClientContext context)
- refresh · method · L86-L89 — @Override public TokenResponse refresh(RefreshRequest request, AuthClientContext context)
