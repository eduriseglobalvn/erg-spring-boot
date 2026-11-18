# src/main/java/com/erg/ergspringboot/calendar/CalendarCommandPort.java

- CalendarCommandPort · interface · L10-L21 — public interface CalendarCommandPort
- preview · method · L11-L11 — CalendarPreviewPayload preview(String tenantId, CalendarBulkCreateRequest input, String userId);
- payloadHash · method · L12-L12 — String payloadHash(CalendarBulkCreateRequest input);
- create · method · L13-L13 — CalendarBulkPayload create(String tenantId, CalendarBulkCreateRequest input, String userId);
- publishBatch · method · L14-L14 — CalendarBatchPayload publishBatch(String tenantId, String batchId, String userId);
- cancelBatch · method · L15-L15 — CalendarBatchPayload cancelBatch(String tenantId, String batchId, String userId);
- updateEvent · method · L16-L16 — CalendarEventPayload updateEvent(String tenantId, CalendarEventUpdateRequest input, String userId);
- deleteEvent · method · L17-L17 — CalendarDeletePayload deleteEvent(String tenantId, CalendarEventDeleteRequest input, String userId);
- deleteTeacherSchedule · method · L18-L19 — CalendarDeletePayload deleteTeacherSchedule(String tenantId, String teacherUserId, List<String> schoolIds, String dateFrom, String dateTo, String cancelledBy);
- createRoom · method · L20-L20 — CalendarRoomOption createRoom(String tenantId, String schoolId, String roomName, String createdBy);
