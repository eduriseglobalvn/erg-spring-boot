# src/main/java/com/erg/ergspringboot/learningcontent/internal/LearningContentSupport.java

- LearningContentSupport · class · L17-L116 — final class LearningContentSupport
- LearningContentSupport · method · L19-L20 — private LearningContentSupport()
- required · method · L22-L27 — static String required(String value, String fieldName)
- requiredUpper · method · L29-L31 — static String requiredUpper(String value, String fieldName)
- normalizedOrDefault · method · L33-L38 — static String normalizedOrDefault(String value, String defaultValue)
- blankToNull · method · L40-L42 — static String blankToNull(String value)
- copyMetadata · method · L44-L46 — static Map<String, Object> copyMetadata(Map<String, Object> metadata)
- positive · method · L48-L53 — static Integer positive(Integer value, String fieldName)
- nonNegative · method · L55-L63 — static Long nonNegative(Long value, String fieldName)
- normalizeLimit · method · L65-L73 — static int normalizeLimit(Integer limit)
- SyncReceipts · class · L79-L115 — static final class SyncReceipts
- SyncReceipts · method · L83-L85 — SyncReceipts(LmsSyncOperationService sync)
- reserve · method · L87-L92 — LmsSyncOperationService.Receipt reserve(String tenantId, String accountId, String operationId, String idempotencyKey, String entityType, String entityId, Object payload, Long expectedVersion)
- result · method · L94-L96 — <T> T result(LmsSyncOperationService.Receipt receipt, Class<T> type)
- complete · method · L98-L100 — void complete(LmsSyncOperationService.Receipt receipt, Object result, long version)
- abandon · method · L102-L104 — void abandon(LmsSyncOperationService.Receipt receipt)
- checkVersion · method · L106-L114 — void checkVersion(String operationId, String idempotencyKey, String entityType, String entityId, Long expected, long actual)
