# src/main/java/com/erg/ergspringboot/lcms/quiz/publish/QuizPackageAssembler.java

- QuizPackageAssembler · class · L19-L125 — final class QuizPackageAssembler
- QuizPackageAssembler · method · L27-L30 — QuizPackageAssembler(QuizPackageSigner packageSigner, ObjectMapper objectMapper)
- buildPackage · method · L32-L63 — QuizPackage buildPackage( String tenantId, Quiz quiz, QuizVersion version, String gradingMode, String contentHash, Map<String, Object> packageJson, String canonicalPackagePayload )
- packagePayload · method · L65-L83 — Map<String, Object> packagePayload( String quizId, String versionLabel, CompiledQuiz compiled, String gradingMode )
- canonicalJson · method · L86-L88 — String canonicalJson(Map<String, Object> payload)
- asMap · method · L90-L96 — @SuppressWarnings("unchecked") static Map<String, Object> asMap(Object value)
- canonicalValue · method · L98-L124 — private Object canonicalValue(Object value)
