# src/main/java/com/erg/ergspringboot/calendar/CalendarReadPort.java

- CalendarReadPort · interface · L13-L61 — public interface CalendarReadPort
- eventDetail · method · L15-L15 — CalendarEventResponse eventDetail(String tenantId, String eventId);
- activeRooms · method · L17-L17 — List<CalendarRoomOptionResponse> activeRooms(String tenantId, String schoolId);
- lcmsTeachingCalendarWorkspace · method · L19-L30 — CalendarWorkspaceResponse lcmsTeachingCalendarWorkspace( String tenantId, List<String> schoolIds, String from, String to, String viewMode, List<String> teacherIds, List<String> classIds, List<String> subjectIds, List<String> levelIds, List<String> statuses, ErgPrincipal principal);
- teacherTeachingCalendarWorkspace · method · L32-L43 — CalendarWorkspaceResponse teacherTeachingCalendarWorkspace( String tenantId, String teacherUserId, String from, String to, String viewMode, List<String> schoolIds, List<String> classIds, List<String> subjectIds, List<String> levelIds, List<String> statuses, ErgPrincipal principal);
- studentTeachingCalendarWorkspace · method · L45-L54 — CalendarWorkspaceResponse studentTeachingCalendarWorkspace( String tenantId, String studentUserId, String from, String to, String viewMode, List<String> subjectIds, List<String> levelIds, List<String> statuses, ErgPrincipal principal);
- teachingScheduleBatches · method · L56-L57 — CalendarBatchPageResponse teachingScheduleBatches( String tenantId, String schoolId, String status, Integer page, Integer size);
- teachingScheduleBatch · method · L59-L59 — CalendarBatchDetailResponse teachingScheduleBatch(String tenantId, String batchId);
