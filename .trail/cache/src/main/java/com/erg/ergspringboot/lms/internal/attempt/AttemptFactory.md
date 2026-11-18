# src/main/java/com/erg/ergspringboot/lms/internal/attempt/AttemptFactory.java

- AttemptFactory · class · L20-L104 — final class AttemptFactory
- AttemptFactory · method · L23-L25 — AttemptFactory(AttemptDeadlinePolicy deadlines)
- newAttempt · method · L27-L65 — Attempt newAttempt(String tenant, String student, StartAttemptRequest request, Assignment assignment, Quiz quiz, Optional<QuizPackage> activePackage, OffsetDateTime now, String key)
- canonicalPackageHash · method · L67-L70 — String canonicalPackageHash(QuizPackage pkg, String fallback)
- policySnapshot · method · L72-L96 — private Map<String, Object> policySnapshot(StartAttemptRequest request, Assignment assignment, QuizPackage pkg, String versionId, String packageId, String packageHash, String gradingMode, int questionCount, OffsetDateTime startedAt)
- questionCount · method · L98-L100 — private int questionCount(Quiz quiz)
- totalQuestions · method · L101-L101 — private int totalQuestions(Map<String,Object> json)
- mode · method · L102-L102 — private String mode(String kind)
- blank · method · L103-L103 — private String blank(String value)
