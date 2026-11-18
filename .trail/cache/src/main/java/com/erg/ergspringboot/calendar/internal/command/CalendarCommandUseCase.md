# src/main/java/com/erg/ergspringboot/calendar/internal/command/CalendarCommandUseCase.java

- CalendarCommandUseCase · class · L17-L45 — @Service @Primary public class CalendarCommandUseCase implements CalendarCommandPort
- CalendarCommandUseCase · method · L26-L34 — public CalendarCommandUseCase(CalendarBatchLifecycleUseCase batchLifecycle, CalendarEventMutationUseCase eventMutations, CalendarRoomCommandUseCase roomCommands, CalendarBulkPreviewUseCase bulkPreview, CalendarBulkCreateUseCase bulkCreate)
- preview · method · L36-L36 — @Override public CalendarPreviewPayload preview(String tenantId, CalendarBulkCreateRequest input, String userId)
- payloadHash · method · L37-L37 — @Override public String payloadHash(CalendarBulkCreateRequest input)
- create · method · L38-L38 — @Override @CacheEvict(cacheNames = "calendarWorkspace", allEntries = true) public CalendarBulkPayload create(String tenantId, CalendarBulkCreateRequest input, String userId)
- publishBatch · method · L39-L39 — @Override @CacheEvict(cacheNames = "calendarWorkspace", allEntries = true) public CalendarBatchPayload publishBatch(String tenantId, String batchId, String userId)
- cancelBatch · method · L40-L40 — @Override @CacheEvict(cacheNames = "calendarWorkspace", allEntries = true) public CalendarBatchPayload cancelBatch(String tenantId, String batchId, String userId)
- updateEvent · method · L41-L41 — @Override @CacheEvict(cacheNames = "calendarWorkspace", allEntries = true) public CalendarEventPayload updateEvent(String tenantId, CalendarEventUpdateRequest input, String userId)
- deleteEvent · method · L42-L42 — @Override @CacheEvict(cacheNames = "calendarWorkspace", allEntries = true) public CalendarDeletePayload deleteEvent(String tenantId, CalendarEventDeleteRequest input, String userId)
- deleteTeacherSchedule · method · L43-L43 — @Override @CacheEvict(cacheNames = "calendarWorkspace", allEntries = true) public CalendarDeletePayload deleteTeacherSchedule(String tenantId, String teacherUserId, List<String> schoolIds, String dateFrom, String dateTo, String cancelledBy)
- createRoom · method · L44-L44 — @Override @CacheEvict(cacheNames = "calendarWorkspace", allEntries = true) public CalendarRoomOption createRoom(String tenantId, String schoolId, String roomName, String createdBy)
