# src/main/java/com/erg/ergspringboot/calendar/internal/readmodel/CalendarScheduleBatchQueryUseCase.java

- CalendarScheduleBatchQueryUseCase · class · L15-L26 — @Service public class CalendarScheduleBatchQueryUseCase
- CalendarScheduleBatchQueryUseCase · method · L19-L19 — @Autowired public CalendarScheduleBatchQueryUseCase(ObjectProvider<CalendarBatchRepository> batches,ObjectProvider<CalendarEventRepository> events)
- CalendarScheduleBatchQueryUseCase · method · L20-L20 — public CalendarScheduleBatchQueryUseCase(CalendarBatchRepository batches,CalendarEventRepository events)
- list · method · L21-L21 — public CalendarBatchPageResponse list(String tenantId,String schoolId,String status,Integer page,Integer size)
- detail · method · L22-L22 — public CalendarBatchDetailResponse detail(String tenantId,String batchId)
- batchRepository · method · L23-L23 — private CalendarBatchRepository batchRepository()
- eventRepository · method · L23-L23 — private CalendarEventRepository eventRepository()
- summary · method · L24-L24 — private CalendarBatchSummaryResponse summary(CalendarBatch b)
- blank · method · L25-L25 — private String blank(String v)
- normalize · method · L25-L25 — private String normalize(String v)
