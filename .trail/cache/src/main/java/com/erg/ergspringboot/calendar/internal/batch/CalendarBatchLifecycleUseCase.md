# src/main/java/com/erg/ergspringboot/calendar/internal/batch/CalendarBatchLifecycleUseCase.java

- CalendarBatchLifecycleUseCase · class · L24-L139 — @Service public class CalendarBatchLifecycleUseCase
- CalendarBatchLifecycleUseCase · method · L38-L51 — @Autowired public CalendarBatchLifecycleUseCase( CalendarBatchRepository batches, CalendarEventRepository events, CalendarEventTeacherRepository eventTeachers, ObjectProvider<CalendarConflictService> conflictProvider, ApplicationEventPublisher eventPublisher)
- CalendarBatchLifecycleUseCase · method · L54-L66 — public CalendarBatchLifecycleUseCase( CalendarBatchRepository batches, CalendarEventRepository events, CalendarEventTeacherRepository eventTeachers, CalendarConflictService conflicts, ApplicationEventPublisher eventPublisher)
- publish · method · L68-L106 — @Transactional("postgresTransactionManager") public CalendarBatchPayload publish(String tenantId, String batchId, String actorId)
- cancel · method · L108-L124 — @Transactional("postgresTransactionManager") public CalendarBatchPayload cancel(String tenantId, String batchId, String actorId)
- findBatch · method · L126-L129 — private CalendarBatch findBatch(String tenantId, String batchId)
- conflictService · method · L131-L138 — private CalendarConflictService conflictService()
