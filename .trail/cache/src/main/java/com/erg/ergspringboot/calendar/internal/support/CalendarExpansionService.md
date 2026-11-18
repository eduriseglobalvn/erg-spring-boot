# src/main/java/com/erg/ergspringboot/calendar/internal/support/CalendarExpansionService.java

- CalendarExpansionService · class · L25-L188 — @Service public class CalendarExpansionService
- ExpansionResult · struct · L30-L38 — public record ExpansionResult( List<CalendarEvent> events, List<CalendarEventTeacher> assignments, Map<String, String> clientRowIdByEventId )
- ExpansionResult · method · L35-L37 — public ExpansionResult(List<CalendarEvent> events, List<CalendarEventTeacher> assignments)
- ReferenceData · struct · L40-L46 — public record ReferenceData( Map<String, Classroom> classMap, Map<String, Subject> subjectMap, Map<String, Level> levelMap, Map<String, User> userMap, Map<String, EducationUnit> schoolMap )
- calculateDates · method · L48-L67 — public List<LocalDate> calculateDates(LocalDate applyFrom, int weekday, int repeatWeeks)
- expand · method · L69-L128 — public ExpansionResult expand( CalendarBulkRowRequest row, String batchId, String tenantId, String schoolId, String createdBy, LocalDate applyFrom, int repeatWeeks, ReferenceData refData )
- buildTitle · method · L130-L138 — public String buildTitle(String subjectName, String className)
- resolveSubjectName · method · L140-L148 — private String resolveSubjectName(String subjectId, ReferenceData refData)
- resolveClassName · method · L150-L158 — private String resolveClassName(String classId, ReferenceData refData)
- addTeacherAssignments · method · L160-L187 — private void addTeacherAssignments( CalendarEvent event, List<String> teacherIds, String tenantId, String role, ReferenceData refData, List<CalendarEventTeacher> assignments )
