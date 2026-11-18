# src/main/java/com/erg/ergspringboot/lcms/quiz/publish/QuizPackageSigner.java

- QuizPackageSigner · class · L34-L165 — @Component public class QuizPackageSigner
- QuizPackageSigner · method · L42-L54 — @Autowired public QuizPackageSigner( @Value("${erg.quiz.package.signing-key:}") String signingKey, @Value("${erg.quiz.package.public-key-id:unset}") String publicKeyId, @Value("${erg.quiz.package.signing-algorithm:HMAC-SHA256}") String algorithm, @Value("${erg.quiz.package.ed25519-private-key:}") String ed25519PrivateKey, @Value("${erg.quiz.package.active-key-id:}") String activeKeyId, Environment environment )
- QuizPackageSigner · method · L56-L67 — QuizPackageSigner(String signingKey, String publicKeyId, String algorithm, String ed25519PrivateKey, String activeKeyId, Map<String, String> ringKeys)
- QuizPackageSigner · method · L70-L72 — public QuizPackageSigner(String signingKey, String publicKeyId)
- QuizPackageSigner · method · L74-L76 — public QuizPackageSigner(String signingKey, String publicKeyId, String algorithm, String ed25519PrivateKey)
- publicKeyId · method · L78-L80 — public String publicKeyId()
- signatureAlgorithm · method · L82-L84 — public String signatureAlgorithm()
- contentHash · method · L86-L94 — public String contentHash(String canonicalPayload)
- verify · method · L97-L105 — public boolean verify(String canonicalPayload, String signature, String keyId)
- sign · method · L107-L109 — public String sign(String canonicalPayload)
- signWith · method · L111-L137 — private String signWith(String canonicalPayload, String keyId)
- normalizeAlgorithm · method · L139-L144 — private String normalizeAlgorithm(String value)
- loadEd25519Key · method · L146-L155 — private PrivateKey loadEd25519Key(String selectedAlgorithm, String encoded)
- hexEncode · method · L157-L164 — private String hexEncode(byte[] bytes)
