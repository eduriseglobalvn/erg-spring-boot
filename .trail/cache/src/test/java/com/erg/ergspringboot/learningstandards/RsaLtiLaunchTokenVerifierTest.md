# src/test/java/com/erg/ergspringboot/learningstandards/RsaLtiLaunchTokenVerifierTest.java

- RsaLtiLaunchTokenVerifierTest · class · L19-L85 — class RsaLtiLaunchTokenVerifierTest
- setUp · method · L24-L32 — @BeforeEach void setUp() throws Exception
- verifiesSignedRs256LaunchAndAllowlistedTarget · method · L34-L42 — @Test void verifiesSignedRs256LaunchAndAllowlistedTarget() throws Exception
- rejectsWrongNonceAudienceAlgorithmAndTargetHost · method · L44-L56 — @Test void rejectsWrongNonceAudienceAlgorithmAndTargetHost() throws Exception
- token · method · L58-L79 — private String token(String algorithm, String target, String nonce, String audience) throws Exception
- publicKeyPem · method · L81-L84 — private String publicKeyPem()
