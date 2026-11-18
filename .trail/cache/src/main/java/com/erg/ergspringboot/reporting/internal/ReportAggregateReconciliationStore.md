# src/main/java/com/erg/ergspringboot/reporting/internal/ReportAggregateReconciliationStore.java

- ReportAggregateReconciliationStore · interface · L6-L11 — public interface ReportAggregateReconciliationStore
- claim · method · L7-L7 — List<Task> claim(int limit);
- reconcile · method · L8-L8 — void reconcile(Task task);
- Task · struct · L10-L10 — record Task(String tenantId, String aggregateId, OffsetDateTime sourceUpdatedAt)
