# src/main/java/com/erg/ergspringboot/calendar/CalendarPublishedBatchProjection.java

- CalendarPublishedBatchProjection · interface · L7-L16 — public interface CalendarPublishedBatchProjection
- findPublishedBatch · method · L9-L9 — Optional<PublishedBatch> findPublishedBatch(String tenantId, String batchId);
- PublishedBatch · struct · L11-L15 — record PublishedBatch(String batchId, String schoolId, int sessionCount, List<String> teacherIds)
