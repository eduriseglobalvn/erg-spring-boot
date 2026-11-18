# src/main/java/com/erg/ergspringboot/common/request/calendar/CalendarRequests.java

- CalendarRequests · class · L6-L164 — public final class CalendarRequests
- CalendarRequests · method · L8-L8 — private CalendarRequests()
- CalendarWorkspaceRequest · struct · L10-L30 — public record CalendarWorkspaceRequest( String tenantId, String from, String to, String viewMode, List<String> schoolIds, List<String> teacherIds, List<String> classIds, List<String> subjectIds, List<String> levelIds, List<String> statuses )
- empty · method · L22-L29 — public static CalendarWorkspaceRequest empty()
- MyCalendarRequest · struct · L32-L42 — public record MyCalendarRequest( String tenantId, String from, String to, String viewMode, List<String> schoolIds, List<String> classIds, List<String> subjectIds, List<String> levelIds, List<String> statuses )
- MyStudentCalendarInput · struct · L44-L52 — public record MyStudentCalendarInput( String tenantId, String from, String to, String viewMode, List<String> subjectIds, List<String> levelIds, List<String> statuses )
- CalendarBulkCreateRequest · struct · L54-L65 — public record CalendarBulkCreateRequest( String tenantId, String idempotencyKey, String schoolId, String academicYear, String applyFrom, int repeatWeeks, String note, boolean overrideConflicts, String resolveMode, List<CalendarBulkRowRequest> rows )
- CalendarBulkRowRequest · struct · L67-L83 — public record CalendarBulkRowRequest( String clientRowId, List<String> classIds, int weekday, String session, int periodStart, int periodCount, String startTime, String endTime, String subjectId, String levelId, String roomId, String roomName, List<String> mainTeacherIds, List<String> assistantTeacherIds, String note )
- CalendarEventUpdateRequest · struct · L85-L91 — public record CalendarEventUpdateRequest( String tenantId, String eventId, String roomId, String roomName, String note )
- CalendarEventDeleteRequest · struct · L93-L96 — public record CalendarEventDeleteRequest( String tenantId, String eventId )
- TeachingScheduleBatchListRequest · struct · L98-L104 — public record TeachingScheduleBatchListRequest( String tenantId, String schoolId, String status, Integer page, Integer size )
- TeachingScheduleBatchDetailRequest · struct · L106-L109 — public record TeachingScheduleBatchDetailRequest( String tenantId, String batchId )
- DeleteTeacherScheduleRequest · struct · L111-L117 — public record DeleteTeacherScheduleRequest( String tenantId, String teacherUserId, List<String> schoolIds, String dateFrom, String dateTo )
- PublishBatchRequest · struct · L119-L121 — public record PublishBatchRequest( String batchId )
- CancelBatchRequest · struct · L123-L125 — public record CancelBatchRequest( String batchId )
- CreateRoomRequest · struct · L127-L131 — public record CreateRoomRequest( String tenantId, String schoolId, String roomName )
- CalendarExcelImportRequest · struct · L147-L158 — public record CalendarExcelImportRequest( String tenantId, String schoolId, String academicYear, String applyFrom, int repeatWeeks, String note, boolean overrideConflicts, String resolveMode, byte[] fileData, String fileName )
- CalendarResolveMode · enum · L160-L163 — public enum CalendarResolveMode
