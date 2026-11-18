# src/main/java/com/erg/ergspringboot/calendar/internal/support/CalendarConflictService.java

- CalendarConflictService · class · L23-L328 — @Service public class CalendarConflictService
- CalendarConflictService · method · L30-L36 — public CalendarConflictService(CalendarEventRepository eventRepository, CalendarEventTeacherRepository eventTeacherRepository, CalendarConflictRepository conflictRepository)
- ResolveResult · struct · L38-L41 — public record ResolveResult( List<CalendarConflictResponse> resolvedConflicts, Set<String> eventIdsToDelete )
- detectConflicts · method · L43-L48 — public List<CalendarConflictResponse> detectConflicts( String tenantId, List<CalendarEvent> candidateEvents, List<CalendarEventTeacher> candidateTeachers)
- detectConflicts · method · L50-L204 — public List<CalendarConflictResponse> detectConflicts( String tenantId, List<CalendarEvent> candidateEvents, List<CalendarEventTeacher> candidateTeachers, Map<String, String> clientRowIdByEventId)
- ConflictKey · struct · L206-L206 — private record ConflictKey(String code, String clientRowId, String existingEventId)
- addPairwiseConflicts · method · L208-L228 — private static void addPairwiseConflicts( List<CalendarEvent> events, List<CalendarConflictResponse> conflicts, Map<String, String> clientRowIdByEventId, String code, String severity, String message)
- hasRoom · method · L230-L232 — private static boolean hasRoom(CalendarEvent event)
- roomKey · method · L234-L236 — private static String roomKey(CalendarEvent event)
- resolveConflictsByDeletion · method · L238-L277 — public ResolveResult resolveConflictsByDeletion( String tenantId, List<CalendarConflictResponse> conflicts, List<String> managedSchoolIds)
- isOverlapping · method · L279-L285 — private static boolean isOverlapping(CalendarEvent a, CalendarEvent b)
- persistConflicts · method · L287-L311 — @Transactional("postgresTransactionManager") public List<CalendarConflictResponse> persistConflicts(String tenantId, String batchId, List<CalendarConflictResponse> conflicts)
- markConflictsResolved · method · L313-L327 — @Transactional("postgresTransactionManager") public void markConflictsResolved(String tenantId, String batchId, String resolvedBy)
