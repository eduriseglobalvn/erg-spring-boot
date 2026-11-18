# src/main/java/com/erg/ergspringboot/lms/internal/quiz/runtime/AttemptEventRecorder.java

- AttemptEventRecorder · class · L19-L98 — @Service @Transactional(value = "postgresTransactionManager") public class AttemptEventRecorder
- AttemptEventRecorder · method · L25-L27 — public AttemptEventRecorder(AttemptEventRepository attemptEventRepository)
- record · method · L30-L60 — public void record( String eventId, String tenantId, String attemptId, String quizId, String packageId, String type, String questionId, Object answer, Map<String, Object> result, OffsetDateTime clientCreatedAt )
- recordClientBatch · method · L63-L82 — @SuppressWarnings("unchecked") public void recordClientBatch(String tenantId, String attemptId, String quizId, String packageId, List<Map<String, Object>> events)
- parseTime · method · L84-L93 — private OffsetDateTime parseTime(Object value)
- string · method · L95-L97 — private String string(Object value)
