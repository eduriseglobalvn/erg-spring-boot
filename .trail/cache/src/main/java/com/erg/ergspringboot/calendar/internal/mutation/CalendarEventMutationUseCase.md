# src/main/java/com/erg/ergspringboot/calendar/internal/mutation/CalendarEventMutationUseCase.java

- CalendarEventMutationUseCase · class · L31-L166 — @Service public class CalendarEventMutationUseCase
- CalendarEventMutationUseCase · method · L43-L48 — public CalendarEventMutationUseCase( CalendarEventRepository events, CalendarEventTeacherRepository eventTeachers)
- update · method · L50-L61 — @Transactional("postgresTransactionManager") public CalendarEventPayload update( String tenantId, CalendarEventUpdateRequest input, String actorId)
- delete · method · L63-L71 — @Transactional("postgresTransactionManager") public CalendarDeletePayload delete( String tenantId, CalendarEventDeleteRequest input, String actorId)
- deleteTeacherSchedule · method · L73-L104 — @Transactional("postgresTransactionManager") public CalendarDeletePayload deleteTeacherSchedule( String tenantId, String teacherUserId, List<String> schoolIds, String dateFrom, String dateTo, String actorId)
- findEvent · method · L106-L109 — private CalendarEvent findEvent(String eventId)
- requiredDate · method · L111-L120 — private static LocalDate requiredDate(String value, String field)
- assertTenant · method · L122-L126 — private void assertTenant(String actualTenantId, String expectedTenantId)
- toResponse · method · L128-L155 — private CalendarEventResponse toResponse(CalendarEvent event)
- colorGroup · method · L157-L165 — private CalendarColorGroupResponse colorGroup(String subjectId)
