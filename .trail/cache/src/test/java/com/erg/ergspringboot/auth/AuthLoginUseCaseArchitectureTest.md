# src/test/java/com/erg/ergspringboot/auth/AuthLoginUseCaseArchitectureTest.java

- AuthLoginUseCaseArchitectureTest · class · L10-L67 — class AuthLoginUseCaseArchitectureTest
- loginPolicyAndTokenIssuanceHaveAnInternalTransactionalOwner · method · L12-L23 — @Test void loginPolicyAndTokenIssuanceHaveAnInternalTransactionalOwner() throws Exception
- loginCollaboratorsRunInsideTheUseCaseTransactionWithoutTheirOwnProxyBoundary · method · L25-L50 — @Test void loginCollaboratorsRunInsideTheUseCaseTransactionWithoutTheirOwnProxyBoundary() throws Exception
- credentialChecksKeepLockoutBeforePasswordAndPasswordBeforeAccountStatus · method · L52-L60 — @Test void credentialChecksKeepLockoutBeforePasswordAndPasswordBeforeAccountStatus() throws Exception
- login · method · L62-L66 — private static String login(String className) throws Exception
