# src/main/java/com/erg/ergspringboot/calendar/internal/readmodel/CalendarWorkspaceAssembler.java

- CalendarWorkspaceAssembler · class · L23-L144 — @Service public class CalendarWorkspaceAssembler
- filterOptions · method · L26-L62 — public CalendarFilterOptionsResponse filterOptions( List<CalendarEvent> events, Map<String, List<CalendarEventTeacher>> assignmentsByEvent, CalendarReferenceMaps references, String viewMode)
- laneSummaries · method · L64-L80 — public List<CalendarLaneSummaryResponse> laneSummaries( List<CalendarEvent> events, Map<String, List<CalendarEventTeacher>> assignmentsByEvent, CalendarReferenceMaps references, String viewMode)
- summariesByKey · method · L82-L96 — private List<CalendarLaneSummaryResponse> summariesByKey( List<CalendarEvent> events, Function<CalendarEvent, String> keyExtractor, Function<String, String> labelResolver, Function<String, String> colorResolver)
- teacherSummaries · method · L98-L114 — private List<CalendarLaneSummaryResponse> teacherSummaries( List<CalendarEvent> events, Map<String, List<CalendarEventTeacher>> assignmentsByEvent, CalendarReferenceMaps references)
- schoolName · method · L116-L119 — private String schoolName(String id, CalendarReferenceMaps references)
- className · method · L121-L124 — private String className(String id, CalendarReferenceMaps references)
- subjectName · method · L126-L129 — private String subjectName(String id, CalendarReferenceMaps references)
- levelName · method · L131-L134 — private String levelName(String id, CalendarReferenceMaps references)
- teacherName · method · L136-L139 — private String teacherName(String id, CalendarReferenceMaps references)
- teacherColor · method · L141-L143 — private String teacherColor(String id, CalendarReferenceMaps references)
